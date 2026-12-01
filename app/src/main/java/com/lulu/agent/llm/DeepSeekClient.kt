package com.lulu.agent.llm

import android.util.Log
import com.lulu.agent.accessibility.model.ScrapedRawJob
import com.lulu.agent.accessibility.model.UnreadChatSession
import com.lulu.agent.data.local.entity.ChatMessageEntity
import com.lulu.agent.data.local.entity.LLMAuditLogEntity
import com.lulu.agent.data.repository.ConfigRepository
import com.lulu.agent.data.repository.JobRepository
import com.lulu.agent.llm.api.OpenAiCompatibleTransport
import com.lulu.agent.llm.config.LlmConfig
import com.lulu.agent.llm.limiter.DeduplicationCache
import com.lulu.agent.llm.limiter.TokenUsageTracker
import com.lulu.agent.llm.model.request.DeepSeekChatRequest
import com.lulu.agent.llm.model.response.ChatGenerationResponse
import com.lulu.agent.llm.model.response.DialogueReplyResponse
import com.lulu.agent.llm.model.response.JDEvalResponse
import com.lulu.agent.llm.model.response.LlmOutputParser
import com.lulu.agent.llm.prompt.PromptManager
import kotlinx.coroutines.CancellationException
import com.lulu.agent.data.local.entity.JobEntity

/**
 * 可配置双协议大模型网络门面单例
 */
class DeepSeekClient(
    private val configRepository: ConfigRepository,
    private val jobRepository: JobRepository,
    private val tokenUsageTracker: TokenUsageTracker,
    private val promptManager: PromptManager
) {

    private val tag = "DeepSeekClient"

    private val transport = OpenAiCompatibleTransport()
    private var cacheConfig: LlmConfig? = null
    private var cacheGeneration = 0L

    @Synchronized
    private fun cacheScope(config: LlmConfig): String {
        if (cacheConfig != config) {
            cacheConfig = config
            cacheGeneration++
        }
        return cacheGeneration.toString()
    }

    private suspend fun <T> apiResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Result.failure(e)
    }

    companion object {

        @Volatile
        private var instance: DeepSeekClient? = null

        fun getInstance(
            configRepository: ConfigRepository,
            jobRepository: JobRepository,
            tokenUsageTracker: TokenUsageTracker,
            promptManager: PromptManager
        ): DeepSeekClient {
            return instance ?: synchronized(this) {
                instance ?: DeepSeekClient(
                    configRepository,
                    jobRepository,
                    tokenUsageTracker,
                    promptManager
                ).also { instance = it }
            }
        }
    }

    // ==================== 核心业务暴露 API ====================

    /**
     * 评估岗位契合度（包含缓存拦截、预算校验、3次重试与审计日志）
     */
    suspend fun evaluateJob(rawJob: ScrapedRawJob): Result<JDEvalResponse> {
        val config = try { configRepository.getLlmConfig().validated() } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        val scope = cacheScope(config)
        val jdText = rawJob.jobDescription

        // 1. 指纹缓存前置拦截 (0 Token 消耗)
        val cached = DeduplicationCache.getCachedEvaluation(jdText, scope)
        if (cached != null) {
            Log.i(tag, "🎯 命中内存指纹缓存，复用前序评估结果: ${cached.matchScore}分")
            return Result.success(cached)
        }

        // 2. 每日预算熔断校验
        if (tokenUsageTracker.isBudgetExceeded()) {
            val msg = "今日模型预算已超出限额，自动化熔断保护"
            Log.e(tag, msg)
            return Result.failure(IllegalStateException(msg))
        }

        // 3. 构建请求体（强制非流式与 JSON 输出）
        val request = promptManager.buildEvaluationRequest(rawJob, model = config.model).copy(stream = false)
        val startTime = System.currentTimeMillis()

        // 4. 执行网络调用
        val networkResult = apiResult {
            transport.generate(config, request.messages.first().content, request.messages.last().content, request.temperature)
        }

        val duration = System.currentTimeMillis() - startTime

        return networkResult.fold(
            onSuccess = { response ->
                val rawJson = response.text
                val promptTokens = response.inputTokens
                val completionTokens = response.outputTokens
                val totalTokens = response.totalTokens

                try {
                    val evalResponse = LlmOutputParser.evaluation(rawJson)

                    DeduplicationCache.putEvaluation(jdText, evalResponse, scope)
                    tokenUsageTracker.recordTokens(promptTokens, completionTokens)
                    jobRepository.recordLLMAudit(
                        scene = LLMAuditLogEntity.SCENE_EVALUATE,
                        jobId = rawJob.resolveJobId(),
                        modelName = request.model,
                        prompt = request.messages.lastOrNull()?.content ?: "",
                        response = rawJson,
                        promptTokens = promptTokens,
                        completionTokens = completionTokens,
                        totalTokens = totalTokens,
                        durationMs = duration,
                        isSuccess = true
                    )

                    Log.i(tag, "✅ 岗位评估成功 | 评分: ${evalResponse.matchScore} | 耗时: ${duration}ms")
                    Result.success(evalResponse)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    val parseErr = "岗位评估结果处理失败"
                    Log.e(tag, parseErr)
                    recordFailedAudit(rawJob.resolveJobId(), request, rawJson, duration, parseErr)
                    Result.failure(e)
                }
            },
            onFailure = { error ->
                Log.e(tag, "❌ 评估网络请求重试耗尽失败: ${error.message}")
                recordFailedAudit(rawJob.resolveJobId(), request, "", duration, error.message ?: "未知网络异常")
                Result.failure(error)
            }
        )
    }

    /**
     * 生成定制破冰问候语
     */
    suspend fun generateGreeting(
        rawJob: ScrapedRawJob,
        highlights: List<String>
    ): Result<ChatGenerationResponse> {
        val config = try { configRepository.getLlmConfig().validated() } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        if (tokenUsageTracker.isBudgetExceeded()) {
            return Result.failure(IllegalStateException("今日大模型预算超标，已终止话术生成"))
        }

        val request = promptManager.buildGreetingRequest(rawJob, highlights, model = config.model).copy(stream = false)
        val startTime = System.currentTimeMillis()

        val networkResult = apiResult {
            transport.generate(config, request.messages.first().content, request.messages.last().content, request.temperature)
        }

        val duration = System.currentTimeMillis() - startTime

        return networkResult.fold(
            onSuccess = { response ->
                val rawJson = response.text
                val promptTokens = response.inputTokens
                val completionTokens = response.outputTokens
                val totalTokens = response.totalTokens

                try {
                    val chatResponse = LlmOutputParser.greeting(rawJson)

                    tokenUsageTracker.recordTokens(promptTokens, completionTokens)
                    jobRepository.recordLLMAudit(
                        scene = LLMAuditLogEntity.SCENE_GREETING,
                        jobId = rawJob.resolveJobId(),
                        modelName = request.model,
                        prompt = request.messages.lastOrNull()?.content ?: "",
                        response = rawJson,
                        promptTokens = promptTokens,
                        completionTokens = completionTokens,
                        totalTokens = totalTokens,
                        durationMs = duration,
                        isSuccess = true
                    )

                    Log.i(tag, "✅ 问候语生成成功: ${chatResponse.greetingText}")
                    Result.success(chatResponse)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    val parseErr = "问候语结果处理失败"
                    Log.e(tag, parseErr)
                    recordFailedAudit(rawJob.resolveJobId(), request, rawJson, duration, parseErr)
                    Result.failure(e)
                }
            },
            onFailure = { error ->
                recordFailedAudit(rawJob.resolveJobId(), request, "", duration, error.message ?: "网络异常")
                Result.failure(error)
            }
        )
    }

    /**
     * 生成多轮深入对话答复与熔断决策
     */
    suspend fun generateDialogueReply(
        session: UnreadChatSession,
        chatHistory: List<ChatMessageEntity>,
        resolvedJobId: String = session.resolveJobId()
    ): Result<DialogueReplyResponse> {
        val config = try { configRepository.getLlmConfig().validated() } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        if (tokenUsageTracker.isBudgetExceeded()) {
            return Result.failure(IllegalStateException("今日大模型预算超标，已暂停消息自动回复"))
        }

        val request = promptManager.buildDialogueRequest(session, chatHistory, model = config.model).copy(stream = false)
        val startTime = System.currentTimeMillis()

        val networkResult = apiResult {
            transport.generate(config, request.messages.first().content, request.messages.last().content, request.temperature)
        }

        val duration = System.currentTimeMillis() - startTime

        return networkResult.fold(
            onSuccess = { response ->
                val rawJson = response.text
                val promptTokens = response.inputTokens
                val completionTokens = response.outputTokens
                val totalTokens = response.totalTokens

                try {
                    val dialogueResp = LlmOutputParser.dialogue(rawJson)

                    tokenUsageTracker.recordTokens(promptTokens, completionTokens)
                    jobRepository.recordLLMAudit(
                        scene = "CHAT_DIALOGUE",
                        jobId = resolvedJobId,
                        modelName = request.model,
                        prompt = request.messages.lastOrNull()?.content ?: "",
                        response = rawJson,
                        promptTokens = promptTokens,
                        completionTokens = completionTokens,
                        totalTokens = totalTokens,
                        durationMs = duration,
                        isSuccess = true
                    )

                    Log.i(tag, "✅ 智能答复生成成功 | 决策: ${dialogueResp.decision} | 原因: ${dialogueResp.reason}")
                    Result.success(dialogueResp)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    val parseErr = "对话回复结果处理失败"
                    Log.e(tag, parseErr)
                    recordFailedAudit(resolvedJobId, request, rawJson, duration, parseErr)
                    Result.failure(e)
                }
            },
            onFailure = { error ->
                recordFailedAudit(resolvedJobId, request, "", duration, error.message ?: "网络异常")
                Result.failure(error)
            }
        )
    }
    /**
     * 设置页面连通性测试
     */
    suspend fun testConnection(config: LlmConfig): Result<Boolean> = apiResult {
        val response = transport.generate(
            config.validated(),
            "你是一个连通性测试助手，必须输出合法 JSON: {\"status\": \"ok\"}",
            "ping"
        )
        LlmOutputParser.ping(response.text)
    }

    /**
     * 对已记录岗位进行深度推理剖析（纯文本输出，供详情页懒加载并缓存）
     */
    suspend fun analyzeJobDeeply(job: JobEntity): Result<String> {
        val storedConfig = try { configRepository.getLlmConfig().validated() } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        if (tokenUsageTracker.isBudgetExceeded()) {
            return Result.failure(IllegalStateException("今日模型预算已超出限额，自动化熔断保护"))
        }

        // DeepSeek 默认使用 deepseek-reasoner；自定义服务商保留用户原有模型
        val targetConfig = if (storedConfig.endpoint().host == "api.deepseek.com") {
            storedConfig.copy(model = DeepSeekChatRequest.MODEL_REASONER)
        } else {
            storedConfig
        }

        val (systemPrompt, userPrompt) = promptManager.buildDeepAnalysisPrompts(job)
        val startTime = System.currentTimeMillis()

        val networkResult = apiResult {
            transport.generate(
                config = targetConfig,
                system = systemPrompt,
                user = userPrompt,
                temperature = null,
                jsonMode = false,
                timeoutSeconds = 180L
            )
        }

        val duration = System.currentTimeMillis() - startTime
        return networkResult.fold(
            onSuccess = { response ->
                val text = response.text.trim()
                if (text.isBlank()) {
                    val err = "模型未返回有效分析内容"
                    jobRepository.recordLLMAudit(
                        scene = "DEEP_ANALYSIS",
                        jobId = job.jobId,
                        modelName = targetConfig.model,
                        prompt = userPrompt,
                        response = "",
                        promptTokens = 0,
                        completionTokens = 0,
                        totalTokens = 0,
                        durationMs = duration,
                        isSuccess = false,
                        errorMessage = err
                    )
                    Result.failure(IllegalStateException(err))
                } else {
                    tokenUsageTracker.recordTokens(response.inputTokens, response.outputTokens)
                    jobRepository.recordLLMAudit(
                        scene = "DEEP_ANALYSIS",
                        jobId = job.jobId,
                        modelName = targetConfig.model,
                        prompt = userPrompt,
                        response = text,
                        promptTokens = response.inputTokens,
                        completionTokens = response.outputTokens,
                        totalTokens = response.totalTokens,
                        durationMs = duration,
                        isSuccess = true
                    )
                    Log.i(tag, "✅ 岗位深度分析完成 | 模型: ${targetConfig.model} | 耗时: ${duration}ms")
                    Result.success(text)
                }
            },
            onFailure = { error ->
                val errMsg = error.message ?: "网络异常"
                jobRepository.recordLLMAudit(
                    scene = "DEEP_ANALYSIS",
                    jobId = job.jobId,
                    modelName = targetConfig.model,
                    prompt = userPrompt,
                    response = "",
                    promptTokens = 0,
                    completionTokens = 0,
                    totalTokens = 0,
                    durationMs = duration,
                    isSuccess = false,
                    errorMessage = errMsg
                )
                Result.failure(error)
            }
        )
    }

    private suspend fun recordFailedAudit(
        jobId: String,
        request: DeepSeekChatRequest,
        rawResponse: String,
        durationMs: Long,
        error: String
    ) {
        jobRepository.recordLLMAudit(
            scene = "API_REQUEST_FAILED",
            jobId = jobId,
            modelName = request.model,
            prompt = request.messages.lastOrNull()?.content ?: "",
            response = rawResponse,
            promptTokens = 0,
            completionTokens = 0,
            totalTokens = 0,
            durationMs = durationMs,
            isSuccess = false,
            errorMessage = error
        )
    }
}