package com.lulu.agent.ui.dashboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.lulu.agent.LuluApp
import com.lulu.agent.data.local.entity.ChatMessageEntity
import com.lulu.agent.data.local.entity.JobEntity
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 岗位详情与深度剖析页（顶部基础信息 + 下方四 Tab：初筛摘要 / 岗位描述 / 深度分析 / 沟通历程）
 */
class JobDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_JOB_ID = "extra_job_id"
        private const val TAB_SUMMARY = 0
        private const val TAB_JD = 1
        private const val TAB_ANALYSIS = 2
        private const val TAB_CHAT = 3
    }

    private val colorBg = Color.parseColor("#F8F9FB")
    private val colorCard = Color.WHITE
    private val colorCardStroke = Color.parseColor("#F0F2F5")
    private val colorPrimary = Color.parseColor("#FA6542")
    private val colorPrimarySoft = Color.parseColor("#FFF4F0")
    private val colorTextMain = Color.parseColor("#1F2329")
    private val colorTextSub = Color.parseColor("#8F959E")
    private val colorThoughtBg = Color.parseColor("#F4F6F9")
    private val colorError = Color.parseColor("#E05244")

    private lateinit var titleTv: TextView
    private lateinit var salaryTv: TextView
    private lateinit var metaTv: TextView
    private lateinit var statusChipTv: TextView
    private lateinit var hrTv: TextView

    private lateinit var contentScroll: ScrollView
    private val tabButtons = mutableListOf<TextView>()
    private val tabPanels = mutableListOf<View>()

    // Tab 1: 初筛摘要
    private lateinit var summaryStatusTv: TextView
    private lateinit var summaryScoreTv: TextView
    private lateinit var evalSummaryTv: TextView
    private lateinit var suggestedGreetingContainer: LinearLayout
    private lateinit var suggestedGreetingTv: TextView

    // Tab 2: 岗位描述
    private lateinit var jdContentTv: TextView

    // Tab 3: 深度分析
    private lateinit var analysisIdleTipTv: TextView
    private lateinit var loadingContainer: LinearLayout
    private lateinit var loadingTipTv: TextView
    private lateinit var retryBtn: TextView
    private lateinit var analysisContentTv: TextView

    // Tab 4: 沟通历程
    private lateinit var chatCountTv: TextView
    private lateinit var chatEmptyTv: TextView
    private lateinit var chatListContainer: LinearLayout

    private var currentJob: JobEntity? = null
    private var currentTabIndex = TAB_SUMMARY
    private var isAnalyzing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(buildUi())

        val jobId = intent.getStringExtra(EXTRA_JOB_ID).orEmpty()
        if (jobId.isBlank()) {
            Toast.makeText(this, "未找到岗位信息", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        loadJobAndChatHistory(jobId)
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorBg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        root.addView(createTopBar())

        val headerWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp2px(16), dp2px(4), dp2px(16), dp2px(8))
        }
        headerWrapper.addView(createBasicInfoCard())
        headerWrapper.addView(createTabBar())
        root.addView(headerWrapper)

        contentScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val tabContentWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp2px(16), dp2px(4), dp2px(16), dp2px(28))
        }

        val summaryPanel = createSummaryTabCard()
        val jdPanel = createJdTabCard()
        val analysisPanel = createDeepAnalysisTabCard()
        val chatPanel = createChatHistoryTabCard()

        tabPanels.addAll(listOf(summaryPanel, jdPanel, analysisPanel, chatPanel))
        tabPanels.forEach { tabContentWrapper.addView(it) }

        contentScroll.addView(tabContentWrapper)
        root.addView(contentScroll)

        selectTab(TAB_SUMMARY, triggerAnalysis = false)
        return root
    }

    private fun createTopBar(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp2px(16), dp2px(12), dp2px(20), dp2px(10))
            setBackgroundColor(colorBg)

            val backBtn = TextView(this@JobDetailActivity).apply {
                text = "‹"
                textSize = 28f
                setTextColor(colorTextMain)
                gravity = Gravity.CENTER
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(dp2px(36), dp2px(36))
                setOnClickListener { finish() }
            }

            val title = TextView(this@JobDetailActivity).apply {
                text = "岗位详情 🦌"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(colorTextMain)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp2px(4) }
            }

            addView(backBtn)
            addView(title)
        }
    }

    private fun createBasicInfoCard(): View {
        val card = createCardLayout()

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleTv = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextMain)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp2px(8)
            }
        }
        salaryTv = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorPrimary)
            includeFontPadding = false
        }
        row1.addView(titleTv)
        row1.addView(salaryTv)
        card.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(8) }
        }
        metaTv = TextView(this).apply {
            textSize = 12f
            setTextColor(colorTextSub)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp2px(8)
            }
        }
        statusChipTv = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setPadding(dp2px(8), dp2px(3), dp2px(8), dp2px(3))
        }
        row2.addView(metaTv)
        row2.addView(statusChipTv)
        card.addView(row2)

        hrTv = TextView(this).apply {
            textSize = 12f
            setTextColor(colorTextSub)
            includeFontPadding = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(6) }
        }
        card.addView(hrTv)

        return card
    }

    private fun createTabBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp2px(14).toFloat()
                setColor(colorCard)
                setStroke(dp2px(1), colorCardStroke)
            }
            setPadding(dp2px(6), dp2px(6), dp2px(6), dp2px(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }

        val labels = listOf("初筛摘要", "岗位描述", "深度分析", "沟通历程")
        labels.forEachIndexed { index, label ->
            val btn = TextView(this).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(dp2px(4), dp2px(9), dp2px(4), dp2px(9))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { selectTab(index, triggerAnalysis = true) }
            }
            tabButtons.add(btn)
            bar.addView(btn)
        }

        return bar
    }

    private fun createSummaryTabCard(): View {
        val card = createCardLayout()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerTv = TextView(this).apply {
            text = "🎯 初筛摘要与评估"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextMain)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        summaryScoreTv = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setPadding(dp2px(8), dp2px(3), dp2px(8), dp2px(3))
        }
        headerRow.addView(headerTv)
        headerRow.addView(summaryScoreTv)
        card.addView(headerRow)

        summaryStatusTv = TextView(this).apply {
            textSize = 12f
            setTextColor(colorTextSub)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(8) }
        }
        card.addView(summaryStatusTv)

        evalSummaryTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#4E5969"))
            setLineSpacing(dp2px(4).toFloat(), 1.0f)
            setTextIsSelectable(true)
            background = GradientDrawable().apply {
                cornerRadius = dp2px(10).toFloat()
                setColor(colorThoughtBg)
            }
            val p = dp2px(12)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }
        card.addView(evalSummaryTv)

        suggestedGreetingContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = dp2px(10).toFloat()
                setColor(colorPrimarySoft)
            }
            val p = dp2px(12)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }
        val greetingTitleTv = TextView(this).apply {
            text = "💬 初筛破冰话术"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorPrimary)
            includeFontPadding = false
        }
        suggestedGreetingTv = TextView(this).apply {
            textSize = 13f
            setTextColor(colorTextMain)
            setLineSpacing(dp2px(3).toFloat(), 1.0f)
            setTextIsSelectable(true)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(6) }
        }
        suggestedGreetingContainer.addView(greetingTitleTv)
        suggestedGreetingContainer.addView(suggestedGreetingTv)
        card.addView(suggestedGreetingContainer)

        return card
    }

    private fun createJdTabCard(): View {
        val card = createCardLayout()

        val headerTv = TextView(this).apply {
            text = "📄 岗位描述 (JD 原文)"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextMain)
            includeFontPadding = false
        }
        card.addView(headerTv)

        jdContentTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#4E5969"))
            setLineSpacing(dp2px(4).toFloat(), 1.0f)
            setTextIsSelectable(true)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }
        card.addView(jdContentTv)

        return card
    }

    private fun createDeepAnalysisTabCard(): View {
        val card = createCardLayout()

        val headerTv = TextView(this).apply {
            text = "🧠 深度岗位分析"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextMain)
            includeFontPadding = false
        }
        card.addView(headerTv)

        analysisIdleTipTv = TextView(this).apply {
            text = "点击“深度分析”后将按需调用大模型进行剖析，避免额外消耗 Token。"
            textSize = 13f
            setTextColor(colorTextSub)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(12) }
        }
        card.addView(analysisIdleTipTv)

        loadingContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(12) }
        }

        val progressBar = ProgressBar(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp2px(18), dp2px(18)).apply {
                marginEnd = dp2px(8)
            }
        }
        loadingTipTv = TextView(this).apply {
            text = "正在由大模型深度分析该岗位，请稍候..."
            textSize = 13f
            setTextColor(colorTextSub)
            includeFontPadding = false
        }
        loadingContainer.addView(progressBar)
        loadingContainer.addView(loadingTipTv)
        card.addView(loadingContainer)

        retryBtn = TextView(this).apply {
            text = "点击重试"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(colorPrimary)
            background = GradientDrawable().apply {
                cornerRadius = dp2px(10).toFloat()
                setColor(colorPrimarySoft)
            }
            setPadding(dp2px(14), dp2px(8), dp2px(14), dp2px(8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
            setOnClickListener {
                currentJob?.let { startDeepAnalysis(it) }
            }
        }
        card.addView(retryBtn)

        analysisContentTv = TextView(this).apply {
            textSize = 13f
            setTextColor(colorTextMain)
            setLineSpacing(dp2px(4).toFloat(), 1.0f)
            setTextIsSelectable(true)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }
        card.addView(analysisContentTv)

        return card
    }

    private fun createChatHistoryTabCard(): View {
        val card = createCardLayout()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerTv = TextView(this).apply {
            text = "💬 沟通历程"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextMain)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        chatCountTv = TextView(this).apply {
            text = "0 条记录"
            textSize = 11f
            setTextColor(colorTextSub)
            includeFontPadding = false
        }
        headerRow.addView(headerTv)
        headerRow.addView(chatCountTv)
        card.addView(headerRow)

        chatEmptyTv = TextView(this).apply {
            text = "🦌 暂无沟通记录\n向该岗位打招呼或产生多轮对话后，历程会按时间顺序记录在这里~"
            textSize = 13f
            setTextColor(colorTextSub)
            setLineSpacing(dp2px(4).toFloat(), 1.0f)
            gravity = Gravity.CENTER
            setPadding(dp2px(8), dp2px(24), dp2px(8), dp2px(16))
        }
        card.addView(chatEmptyTv)

        chatListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }
        card.addView(chatListContainer)

        return card
    }

    private fun selectTab(index: Int, triggerAnalysis: Boolean) {
        currentTabIndex = index

        tabButtons.forEachIndexed { idx, btn ->
            val selected = idx == index
            btn.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            btn.setTextColor(if (selected) colorPrimary else colorTextSub)
            btn.background = if (selected) {
                GradientDrawable().apply {
                    cornerRadius = dp2px(10).toFloat()
                    setColor(colorPrimarySoft)
                }
            } else {
                null
            }
        }

        tabPanels.forEachIndexed { idx, panel ->
            panel.visibility = if (idx == index) View.VISIBLE else View.GONE
        }
        contentScroll.scrollTo(0, 0)

        if (triggerAnalysis && index == TAB_ANALYSIS) {
            val job = currentJob ?: return
            if (job.deepAnalysis.isNotBlank()) {
                showAnalysisResult(job.deepAnalysis)
            } else if (!isAnalyzing && retryBtn.visibility != View.VISIBLE) {
                startDeepAnalysis(job)
            }
        }
    }

    private fun loadJobAndChatHistory(jobId: String) {
        val app = application as LuluApp
        lifecycleScope.launch {
            val job = app.jobRepository.getJobById(jobId)
            if (job == null) {
                Toast.makeText(this@JobDetailActivity, "岗位记录不存在", Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }

            currentJob = job
            renderBasicInfo(job)
            renderSummaryAndJd(job)

            if (job.deepAnalysis.isNotBlank()) {
                showAnalysisResult(job.deepAnalysis)
            }

            val messages = app.jobRepository.getRecentChatHistory(job.jobId, limit = 200)
            renderChatHistory(messages)
        }
    }

    private fun renderBasicInfo(job: JobEntity) {
        titleTv.text = job.title.ifBlank { "未知岗位" }
        salaryTv.text = job.salaryText

        val comp = job.companyName.trim().ifBlank { "未知公司" }
        val city = job.city.trim().ifBlank { "全国" }
        val time = SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()).format(Date(job.updatedAt))
        val scoreText = if (job.matchScore >= 0) "契合度 ${job.matchScore}分" else "契合度 --"
        metaTv.text = "$comp · $city · $scoreText · 更新于 $time"

        val (statusLabel, textColorHex, bgColorHex) = resolveStatusStyle(job)
        statusChipTv.text = statusLabel
        statusChipTv.setTextColor(Color.parseColor(textColorHex))
        statusChipTv.background = getPillDrawable(bgColorHex)

        val hrInfo = listOf(job.hrName, job.hrTitle, job.hrActiveStatus)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (hrInfo.isNotEmpty()) {
            hrTv.text = "招聘方：$hrInfo"
            hrTv.visibility = View.VISIBLE
        } else {
            hrTv.visibility = View.GONE
        }
    }

    private fun renderSummaryAndJd(job: JobEntity) {
        val (statusLabel, _, _) = resolveStatusStyle(job)
        summaryStatusTv.text = "当前进度：$statusLabel"

        if (job.matchScore >= 70) {
            summaryScoreTv.text = "契合度: ${job.matchScore}分"
            summaryScoreTv.setTextColor(Color.parseColor("#2BA471"))
            summaryScoreTv.background = getPillDrawable("#EBF6F1")
        } else if (job.matchScore in 0..69) {
            summaryScoreTv.text = "契合度: ${job.matchScore}分"
            summaryScoreTv.setTextColor(colorTextSub)
            summaryScoreTv.background = getPillDrawable("#F0F2F5")
        } else {
            summaryScoreTv.text = "契合度: --"
            summaryScoreTv.setTextColor(colorTextSub)
            summaryScoreTv.background = getPillDrawable("#F0F2F5")
        }

        evalSummaryTv.text = when {
            job.isChatClosed -> "🚨 熔断回绝原因：${job.evalReason.ifBlank { "触发求职底线熔断" }}"
            job.evalReason.isNotBlank() -> job.evalReason
            else -> "该岗位由消息列表主动会话接入，暂未经过推荐流模型初筛，无初筛摘要记录。"
        }

        if (job.suggestedGreeting.isNotBlank()) {
            suggestedGreetingTv.text = job.suggestedGreeting
            suggestedGreetingContainer.visibility = View.VISIBLE
        } else {
            suggestedGreetingContainer.visibility = View.GONE
        }

        jdContentTv.text = job.jobDescription.ifBlank { "（该条记录暂未采集到完整岗位 JD 原文）" }
    }

    private fun renderChatHistory(messages: List<ChatMessageEntity>) {
        chatCountTv.text = "${messages.size} 条记录"
        chatListContainer.removeAllViews()

        if (messages.isEmpty()) {
            chatEmptyTv.visibility = View.VISIBLE
            chatListContainer.visibility = View.GONE
            return
        }

        chatEmptyTv.visibility = View.GONE
        chatListContainer.visibility = View.VISIBLE

        val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        messages.forEachIndexed { idx, msg ->
            val bubble = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val bgHex = when (msg.senderRole) {
                    ChatMessageEntity.ROLE_ME -> "#FFF4F0"
                    "ME_ACTION" -> "#EBF6F1"
                    else -> "#F4F6F9"
                }
                background = GradientDrawable().apply {
                    cornerRadius = dp2px(12).toFloat()
                    setColor(Color.parseColor(bgHex))
                }
                val p = dp2px(12)
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp2px(8)
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val roleTv = TextView(this).apply {
                text = when (msg.senderRole) {
                    ChatMessageEntity.ROLE_HR -> "招聘方"
                    ChatMessageEntity.ROLE_ME -> "我 (鹿鹿)"
                    "ME_ACTION" -> "投递动作"
                    else -> msg.senderRole
                }
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(
                    when (msg.senderRole) {
                        ChatMessageEntity.ROLE_ME -> colorPrimary
                        "ME_ACTION" -> Color.parseColor("#2BA471")
                        else -> colorTextMain
                    }
                )
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val timeTv = TextView(this).apply {
                text = sdf.format(Date(msg.timestamp))
                textSize = 10f
                setTextColor(colorTextSub)
                includeFontPadding = false
            }
            topRow.addView(roleTv)
            topRow.addView(timeTv)

            val contentTv = TextView(this).apply {
                text = msg.messageText
                textSize = 13f
                setTextColor(Color.parseColor("#333842"))
                setLineSpacing(dp2px(3).toFloat(), 1.0f)
                setTextIsSelectable(true)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp2px(5) }
            }

            bubble.addView(topRow)
            bubble.addView(contentTv)
            chatListContainer.addView(bubble)
        }
    }

    private fun resolveStatusStyle(job: JobEntity): Triple<String, String, String> {
        if (job.isChatClosed) {
            return Triple("已熔断回绝 ⛔", "#E05244", "#FEECE8")
        }
        return when (job.status) {
            JobEntity.STATUS_CHATTING -> Triple("深入沟通中 💬", "#009688", "#E0F2F1")
            JobEntity.STATUS_DELIVERED -> Triple("已投递 ✨", "#2BA471", "#EBF6F1")
            JobEntity.STATUS_COMMUNICATED -> Triple("已打招呼 💬", "#FA6542", "#FFF4F0")
            JobEntity.STATUS_EVALUATED -> Triple("契合度高 🎯", "#2E7BE6", "#EDF4FE")
            JobEntity.STATUS_REJECTED -> Triple("已跳过", "#E05244", "#FEECE8")
            JobEntity.STATUS_FILTERED_OUT -> Triple("规则过滤", "#E05244", "#FEECE8")
            else -> Triple(job.status, "#8F959E", "#F0F2F5")
        }
    }

    private fun startDeepAnalysis(job: JobEntity) {
        if (isAnalyzing) return
        isAnalyzing = true
        analysisIdleTipTv.visibility = View.GONE
        loadingContainer.visibility = View.VISIBLE
        loadingTipTv.text = "正在由大模型深度分析该岗位，请稍候..."
        loadingTipTv.setTextColor(colorTextSub)
        retryBtn.visibility = View.GONE
        analysisContentTv.visibility = View.GONE

        val app = application as LuluApp
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    app.deepSeekClient.analyzeJobDeeply(job)
                }
                result.fold(
                    onSuccess = { analysis ->
                        app.jobRepository.saveDeepAnalysis(job.jobId, analysis)
                        currentJob = job.copy(deepAnalysis = analysis)
                        showAnalysisResult(analysis)
                    },
                    onFailure = { error ->
                        showAnalysisError(error.message ?: "深度分析失败，请检查配置或网络")
                    }
                )
            } finally {
                isAnalyzing = false
            }
        }
    }

    private fun showAnalysisResult(analysis: String) {
        analysisIdleTipTv.visibility = View.GONE
        loadingContainer.visibility = View.GONE
        retryBtn.visibility = View.GONE
        Markwon.create(this).setMarkdown(analysisContentTv, analysis)
        analysisContentTv.visibility = View.VISIBLE
    }

    private fun showAnalysisError(message: String) {
        analysisIdleTipTv.visibility = View.GONE
        loadingContainer.visibility = View.VISIBLE
        loadingTipTv.text = "⚠️ $message"
        loadingTipTv.setTextColor(colorError)
        retryBtn.visibility = View.VISIBLE
        analysisContentTv.visibility = View.GONE
    }

    private fun createCardLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp2px(16).toFloat()
                setColor(colorCard)
                setStroke(dp2px(1), colorCardStroke)
            }
            val p = dp2px(16)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun getPillDrawable(bgHex: String): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp2px(100).toFloat()
            setColor(Color.parseColor(bgHex))
        }
    }

    private fun dp2px(dp: Int): Int {
        val density = resources.displayMetrics.density
        return (dp * density + 0.5f).toInt()
    }
}