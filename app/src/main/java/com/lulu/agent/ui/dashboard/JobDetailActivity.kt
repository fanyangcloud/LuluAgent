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
import com.lulu.agent.data.local.entity.JobEntity
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 岗位详情与大模型深度剖析页（先展示基础信息，再懒加载并持久化深度分析）
 */
class JobDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_JOB_ID = "extra_job_id"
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
    private lateinit var hrTv: TextView
    private lateinit var evalSummaryTv: TextView
    private lateinit var jdContentTv: TextView

    private lateinit var loadingContainer: LinearLayout
    private lateinit var loadingTipTv: TextView
    private lateinit var retryBtn: TextView
    private lateinit var analysisContentTv: TextView

    private var currentJob: JobEntity? = null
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
        loadJobAndAnalyze(jobId)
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

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp2px(16), dp2px(4), dp2px(16), dp2px(28))
        }

        content.addView(createBasicInfoCard())
        content.addView(createDeepAnalysisCard())
        content.addView(createJdCard())

        scroll.addView(content)
        root.addView(scroll)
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
                text = "岗位详情与深度剖析 🦌"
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
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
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

        metaTv = TextView(this).apply {
            textSize = 12f
            setTextColor(colorTextSub)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(8) }
        }
        card.addView(metaTv)

        hrTv = TextView(this).apply {
            textSize = 12f
            setTextColor(colorTextSub)
            includeFontPadding = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(4) }
        }
        card.addView(hrTv)

        evalSummaryTv = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#4E5969"))
            setLineSpacing(dp2px(3).toFloat(), 1.0f)
            background = GradientDrawable().apply {
                cornerRadius = dp2px(10).toFloat()
                setColor(colorThoughtBg)
            }
            val p = dp2px(10)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp2px(10) }
        }
        card.addView(evalSummaryTv)

        return card
    }

    private fun createDeepAnalysisCard(): View {
        val card = createCardLayout().apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp2px(12)
        }

        val headerTv = TextView(this).apply {
            text = "🧠 深度岗位分析"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextMain)
            includeFontPadding = false
        }
        card.addView(headerTv)

        loadingContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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

    private fun createJdCard(): View {
        val card = createCardLayout().apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp2px(12)
        }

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

    private fun loadJobAndAnalyze(jobId: String) {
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

            if (job.deepAnalysis.isNotBlank()) {
                showAnalysisResult(job.deepAnalysis)
            } else {
                startDeepAnalysis(job)
            }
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

        val hrInfo = listOf(job.hrName, job.hrTitle, job.hrActiveStatus)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (hrInfo.isNotEmpty()) {
            hrTv.text = "招聘方：$hrInfo"
            hrTv.visibility = View.VISIBLE
        } else {
            hrTv.visibility = View.GONE
        }

        val reason = job.evalReason.ifBlank { "状态：${job.status}" }
        evalSummaryTv.text = "🦌 初筛摘要：$reason"

        jdContentTv.text = job.jobDescription.ifBlank { "（该条记录暂未采集到完整岗位 JD 原文）" }
    }

    private fun startDeepAnalysis(job: JobEntity) {
        if (isAnalyzing) return
        isAnalyzing = true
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
        loadingContainer.visibility = View.GONE
        retryBtn.visibility = View.GONE
        Markwon.create(this).setMarkdown(analysisContentTv, analysis)
        analysisContentTv.visibility = View.VISIBLE
    }

    private fun showAnalysisError(message: String) {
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

    private fun dp2px(dp: Int): Int {
        val density = resources.displayMetrics.density
        return (dp * density + 0.5f).toInt()
    }
}