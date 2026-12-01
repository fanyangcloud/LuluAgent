package com.lulu.agent.data.repository

import com.lulu.agent.data.local.AppDatabase
import com.lulu.agent.data.local.entity.ChatMessageEntity
import com.lulu.agent.data.local.entity.CompanyEntity
import com.lulu.agent.data.local.entity.JobEntity
import com.lulu.agent.data.local.entity.LLMAuditLogEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Calendar

class JobRepository(private val db: AppDatabase) {

    private val jobDao = db.jobDao()
    private val companyDao = db.companyDao()
    private val llmAuditDao = db.llmAuditDao()
    private val chatMessageDao = db.chatMessageDao()

    companion object {
        private const val ROLE_ME_ACTION = "ME_ACTION"
        const val RESUME_SENT_MARKER = "[已发送附件简历]"
    }

    // ==================== 1. 岗位发现与状态流转 ====================

    /**
     * 判定该岗位是否可以投递（既未沟通过，公司也不在黑名单）
     */
    suspend fun isJobEligible(jobId: String, companyName: String): Boolean = withContext(Dispatchers.IO) {
        if (jobDao.isJobCommunicated(jobId)) {
            return@withContext false
        }
        if (companyDao.isBlacklisted(companyName)) {
            return@withContext false
        }
        true
    }

    suspend fun recordDiscoveredJob(job: JobEntity): Boolean = withContext(Dispatchers.IO) {
        val rowId = jobDao.insertOrIgnore(job)
        rowId > 0
    }

    suspend fun markJobFilteredOut(jobId: String, reason: String) = withContext(Dispatchers.IO) {
        jobDao.updateStatus(jobId, JobEntity.STATUS_FILTERED_OUT)
    }

    suspend fun saveEvaluationResult(
        jobId: String,
        score: Int,
        reason: String,
        suggestedGreeting: String,
        status: String
    ) = withContext(Dispatchers.IO) {
        jobDao.updateEvaluationResult(
            jobId = jobId,
            score = score,
            reason = reason,
            greeting = suggestedGreeting,
            status = status
        )
    }

    suspend fun markJobCommunicated(jobId: String) = withContext(Dispatchers.IO) {
        jobDao.updateStatus(jobId, JobEntity.STATUS_COMMUNICATED)
    }

    suspend fun markJobDelivered(jobId: String) = withContext(Dispatchers.IO) {
        jobDao.updateStatus(jobId, JobEntity.STATUS_DELIVERED)
    }

    suspend fun getTodayCommunicatedCount(): Int = withContext(Dispatchers.IO) {
        val (start, end) = getTodayTimeRange()
        jobDao.getCommunicatedCountBetween(start, end)
    }

    suspend fun canGreetMoreToday(maxDailyLimit: Int): Boolean = withContext(Dispatchers.IO) {
        getTodayCommunicatedCount() < maxDailyLimit
    }

    suspend fun isCompanyBlacklisted(companyName: String): Boolean = withContext(Dispatchers.IO) {
        companyDao.isBlacklisted(companyName)
    }

    suspend fun addCompanyToBlacklist(companyName: String, reason: String) = withContext(Dispatchers.IO) {
        companyDao.insertOrUpdate(
            CompanyEntity(
                companyName = companyName,
                isBlacklisted = true,
                blacklistReason = reason
            )
        )
    }

    // ==================== 2. 多轮对话与上下文记忆 ====================

    /**
     * 登记单条对话气泡记录（内置去重，防止每次进入房间重复写入旧消息）
     */
    suspend fun recordChatMessage(
        jobId: String,
        senderRole: String,
        messageText: String,
        timestamp: Long = System.currentTimeMillis(),
        targetStatus: String = JobEntity.STATUS_CHATTING
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanText = messageText.trim()
        if (cleanText.isBlank()) return@withContext false

        val exists = chatMessageDao.isMessageExists(jobId, senderRole, cleanText)
        if (!exists) {
            chatMessageDao.insertMessage(
                ChatMessageEntity(
                    jobId = jobId,
                    senderRole = senderRole,
                    messageText = cleanText,
                    timestamp = timestamp,
                    isProcessed = false
                )
            )
            // 同步刷新岗位的最后活跃时间与状态
            jobDao.updateChatActivity(jobId = jobId, status = targetStatus, timestamp = timestamp)
            true
        } else {
            false
        }
    }
    /**
     * 校验该岗位会话是否已经发送过附件简历（持久化防重锁）
     */
    suspend fun hasResumeAttachmentSent(jobId: String): Boolean = withContext(Dispatchers.IO) {
        chatMessageDao.isMessageExists(jobId, ROLE_ME_ACTION, RESUME_SENT_MARKER)
    }

    /**
     * 标记该岗位会话已发送附件简历（写入对话上下文供大模型感知，并更新岗位为已投递）
     */
    suspend fun markResumeAttachmentSent(
        jobId: String,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        recordChatMessage(jobId, ROLE_ME_ACTION, RESUME_SENT_MARKER, timestamp)
        jobDao.updateStatus(jobId, JobEntity.STATUS_DELIVERED)
    }

    /**
     * 获取按时间正序排列的最近 N 轮对话历史（直接可注入 Prompt 作为上下文）
     */
    suspend fun getRecentChatHistory(jobId: String, limit: Int = 10): List<ChatMessageEntity> = withContext(Dispatchers.IO) {
        chatMessageDao.getRecentMessages(jobId, limit).reversed()
    }

    /**
     * 校验当前会话是否已被熔断关闭
     */
    suspend fun isChatClosed(jobId: String): Boolean = withContext(Dispatchers.IO) {
        jobDao.isChatClosed(jobId) == true
    }

    /**
     * 触发熔断：拉黑并关闭当前会话，避免后续 Agent 再次处理
     */
    suspend fun closeChatSession(jobId: String, reason: String) = withContext(Dispatchers.IO) {
        jobDao.markChatClosed(jobId, reason)
    }

    /**
     * 更新为正在深入沟通状态
     */
    suspend fun updateChatActivity(jobId: String) = withContext(Dispatchers.IO) {
        jobDao.updateChatActivity(jobId)
    }

    /**
     * 根据聊天界面信息获取或动态创建 JobEntity
     * 优先按精确 jobId 查找，未命中时按岗位名 + 公司包含关系 + HR 姓名兜底关联已有岗位，防止分裂出空壳记录
     */
    suspend fun findOrCreateJobFromChat(
        title: String,
        companyName: String,
        salaryText: String,
        hrName: String = ""
    ): JobEntity = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanCompany = companyName.trim()
        val cleanSalary = salaryText.trim()
        val cleanHrName = hrName.trim()
        val generatedJobId = md5("${cleanTitle}_${cleanCompany}_$cleanSalary")

        var job = jobDao.findByJobId(generatedJobId)
        if (job == null && cleanTitle.isNotEmpty() && cleanCompany.isNotEmpty()) {
            val strippedTitle = cleanTitle.removeSuffix("...").removeSuffix("…").trim()
            val titlePrefix = if (strippedTitle != cleanTitle && strippedTitle.length >= 4) strippedTitle else ""
            job = jobDao.findBestMatchFromChat(
                title = cleanTitle,
                titlePrefix = titlePrefix,
                companyName = cleanCompany,
                hrName = cleanHrName,
                salaryText = cleanSalary
            )
        }

        if (job == null) {
            job = JobEntity(
                jobId = generatedJobId,
                title = cleanTitle,
                companyName = cleanCompany,
                salaryText = cleanSalary,
                hrName = cleanHrName,
                status = JobEntity.STATUS_CHATTING,
                lastChatTimestamp = System.currentTimeMillis()
            )
            jobDao.insertOrIgnore(job)
        }
        job
    }

    // ==================== 3. 大模型审计流水 ====================

    suspend fun recordLLMAudit(
        scene: String,
        jobId: String,
        modelName: String,
        prompt: String,
        response: String,
        promptTokens: Int,
        completionTokens: Int,
        totalTokens: Int,
        durationMs: Long,
        isSuccess: Boolean,
        errorMessage: String = ""
    ) = withContext(Dispatchers.IO) {
        llmAuditDao.insertLog(
            LLMAuditLogEntity(
                scene = scene,
                jobId = jobId,
                modelName = modelName,
                promptSnapshot = prompt,
                responseRaw = response,
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                durationMs = durationMs,
                isSuccess = isSuccess,
                errorMessage = errorMessage
            )
        )
    }

    suspend fun getTodayTokenCost(): Int = withContext(Dispatchers.IO) {
        val (start, end) = getTodayTimeRange()
        llmAuditDao.getTodayTotalTokens(start, end)
    }

    suspend fun getJobById(jobId: String): JobEntity? = withContext(Dispatchers.IO) {
        jobDao.findByJobId(jobId)
    }

    suspend fun saveDeepAnalysis(jobId: String, analysis: String) = withContext(Dispatchers.IO) {
        jobDao.updateDeepAnalysis(jobId, analysis)
    }

    private fun getTodayTimeRange(): Pair<Long, Long> {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val start = calendar.timeInMillis

        calendar.set(Calendar.HOUR_OF_DAY, 23)
        calendar.set(Calendar.MINUTE, 59)
        calendar.set(Calendar.SECOND, 59)
        calendar.set(Calendar.MILLISECOND, 999)
        val end = calendar.timeInMillis
        return Pair(start, end)
    }

    private fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}