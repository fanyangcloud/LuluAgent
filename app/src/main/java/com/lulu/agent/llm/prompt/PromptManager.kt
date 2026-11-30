package com.lulu.agent.llm.prompt

import com.lulu.agent.accessibility.model.ScrapedRawJob
import com.lulu.agent.accessibility.model.UnreadChatSession
import com.lulu.agent.data.local.entity.ChatMessageEntity
import com.lulu.agent.data.repository.ConfigRepository
import com.lulu.agent.llm.model.request.DeepSeekChatRequest
import com.lulu.agent.data.local.entity.JobEntity

/**
 * 提示词装配中枢
 */
class PromptManager(
    private val configRepository: ConfigRepository
) {

    /**
     * 组装岗位契合度深度评估请求体
     */
    fun buildEvaluationRequest(
        rawJob: ScrapedRawJob,
        model: String = DeepSeekChatRequest.MODEL_CHAT
    ): DeepSeekChatRequest {
        val resume = configRepository.getResumeMarkdown().ifBlank {
            "（求职者未配置简历，请根据一般中高级技术标准严苛评估）"
        }

        val userPrompt = JDEvaluatePrompt.buildUserPrompt(
            candidateResume = resume,
            jobTitle = rawJob.title,
            companyName = rawJob.companyName,
            salaryText = rawJob.salaryText,
            jobDescription = rawJob.jobDescription
        )

        return DeepSeekChatRequest.buildJsonRequest(
            systemPrompt = JDEvaluatePrompt.SYSTEM_PROMPT,
            userPrompt = userPrompt,
            model = model,
            temperature = 0.2 // 评估阶段使用低温度系数，保证推理严谨稳定
        )
    }

    /**
     * 组装个性化破冰打招呼语请求体
     */
    fun buildGreetingRequest(
        rawJob: ScrapedRawJob,
        highlights: List<String> = emptyList(),
        model: String = DeepSeekChatRequest.MODEL_CHAT
    ): DeepSeekChatRequest {
        val resume = configRepository.getResumeMarkdown()

        val userPrompt = IcebreakGreetingPrompt.buildUserPrompt(
            candidateResume = resume,
            jobTitle = rawJob.title,
            companyName = rawJob.companyName,
            jobDescription = rawJob.jobDescription,
            highlights = highlights
        )

        return DeepSeekChatRequest.buildJsonRequest(
            systemPrompt = IcebreakGreetingPrompt.SYSTEM_PROMPT,
            userPrompt = userPrompt,
            model = model,
            temperature = 0.5 // 生成话术使用适中温度，增强行文灵活性
        )
    }

    /**
     * 组装多轮深入沟通与熔断研判请求体
     */
    fun buildDialogueRequest(
        session: UnreadChatSession,
        chatHistory: List<ChatMessageEntity>,
        model: String = DeepSeekChatRequest.MODEL_CHAT
    ): DeepSeekChatRequest {
        val resume = configRepository.getResumeMarkdown().ifBlank {
            "（求职者未配置简历，请依据专业全栈工程师标准沉稳回答）"
        }

        val userPrompt = ChatDialoguePrompt.buildUserPrompt(
            candidateResume = resume,
            jobTitle = session.jobTitle,
            companyName = session.companyName,
            salaryText = session.salaryText,
            chatHistory = chatHistory,
            latestMessage = session.lastMessage
        )

        return DeepSeekChatRequest.buildJsonRequest(
            systemPrompt = ChatDialoguePrompt.SYSTEM_PROMPT,
            userPrompt = userPrompt,
            model = model,
            temperature = 0.4 // 答复阶段适中温度，兼顾情商与规则严谨度
        )
    }

    // 类内新增方法
    /**
     * 组装岗位深度分析提示词（纯文本输出，供 deepseek-reasoner 或自定义模型使用）
     */
    fun buildDeepAnalysisPrompts(job: JobEntity): Pair<String, String> {
        val resume = configRepository.getResumeMarkdown().ifBlank {
            "（求职者未填写简历，请基于中高级软件工程师通用职业发展视角进行深入剖析）"
        }

        val systemPrompt = """你是一名资深的职业规划导师兼技术面试官，擅长结合求职者背景对岗位进行深度拆解。
请针对【目标岗位信息】和【求职者简历】，输出一份结构清晰、真诚客观、具有实战参考价值的深度岗位分析报告（纯文本展示即可，可使用简明小标题或分条阐述，不要输出 JSON）：
1. 核心匹配度与真实竞争力（简历与岗位的强匹配点、短板或潜在压级风险）；
2. 岗位职责与隐含信号拆解（团队技术方向、业务成熟度、隐性加班/外包/稳定性等潜在风险）；
3. 面试准备与沟通破冰建议（建议重点准备的技术问题、可突出的项目亮点、薪资或反问建议）。
要求：语言务实接地气，避免空泛套话，直接给出有价值的判断与建议。"""

        val jd = job.jobDescription.ifBlank { "（暂未抓取到完整岗位 JD 原文，请结合岗位名称、薪资、公司及初筛信息进行推断）" }
        val existingEval = buildString {
            if (job.matchScore >= 0) append("初筛契合度: ${job.matchScore}分")
            if (job.evalReason.isNotBlank()) {
                if (isNotEmpty()) append(" | ")
                append("初筛评语: ${job.evalReason}")
            }
        }.ifBlank { "暂无" }

        val hrInfo = listOf(job.hrName, job.hrTitle, job.hrActiveStatus)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "未知" }

        val userPrompt = """【求职者简历】：
$resume

------------------------
【目标岗位信息】：
- 岗位名称: ${job.title}
- 公司名称: ${job.companyName.ifBlank { "未知" }}
- 薪资区间: ${job.salaryText.ifBlank { "未知" }}
- 工作城市: ${job.city.ifBlank { "未知" }}
- HR 信息: $hrInfo
- 初筛记录: $existingEval
- 岗位职责与要求(JD):
$jd"""

        return systemPrompt to userPrompt
    }
}