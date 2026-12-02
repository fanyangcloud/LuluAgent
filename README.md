<div align="center">

# 🦌 鹿鹿 (Lulu) · 端侧智能求职 Agent
### 首款专为现代求职者打造的 Android 原生 Multi-Agent 治愈系求职搭子

<p align="center">
  <img src="https://img.shields.io/badge/Language-Kotlin_100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/Platform-Android_Native-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/AI_Engine-DeepSeek_R1%2FV3-4D6BFE?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Architecture-Multi--Agent_%2B_FSM-FF6B6B?style=for-the-badge" />
  <img src="https://img.shields.io/badge/License-Apache_2.0-blue?style=for-the-badge" />
</p>

<p align="center">
  <strong>“懂技术的自动化推土机，更懂职场人的温柔治愈系求职搭子。”</strong>
</p>

<p align="center">
  <a href="#-界面一览">界面一览</a> •
  <a href="#-为什么选择鹿鹿">为什么不同</a> •
  <a href="#-系统架构设计">架构设计</a> •
  <a href="#-极速安装使用">极速上手</a> •
  <a href="#-后续规划路线-roadmap">后续规划</a> •
  <a href="#-常见问题与免责声明">免责声明</a>
</p>

---

</div>

## 🎬 实机演示

<p align="center">
  <img src="docs/github_demo.gif" width="340" alt="鹿鹿实机运行演示" />
</p>

<p align="center">
  <sub>1.25x 真实运行演示：端侧感知 → DeepSeek 智能研判 → 拟人手势破冰打招呼</sub>
</p>

---

## 📱 界面一览

<p align="center">
  <img src="docs/lulu_home.png" width="340" alt="鹿鹿主页控制台" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="docs/lulu_records.png" width="340" alt="小鹿探路手账" />
</p>

<p align="center">
  <sub>左：极简纯净的求职主控台（支持今日沟通、智能答复、投递与熔断实时战报） &nbsp;|&nbsp; 右：支持模糊搜索与点进四 Tab 详情的小鹿探路手账</sub>
</p>

---

## 💡 为什么选择 鹿鹿 (Lulu)？

市面上 99% 的自动求职工具都是粗糙的浏览器脚本（Chrome 插件/Playwright），面临着 **Web 端风控频繁封号、Cookie 动辄失效、配置繁琐、无法感知移动端 HR 真实状态** 的硬伤。

**鹿鹿 (Lulu)** 彻底改变了这一切：
- 📱 **真机 Android 原生驱动**：运行在真实手机端，三阶贝塞尔拟人轨迹手势 + 高斯微小抖动，极大降低风控封号风险。
- 🔄 **双循环消息优先调度**：先处理未读消息信箱，HR 来信极速智能应答；信箱清空后自动切回推荐流探路，配额耗尽自动转入全天候消息值守。
- 📄 **索要简历自动投递**：精准识别 HR 索要附件简历意图并自动点选发送，配合单会话持久化防重锁，同一对话绝不重复投递。
- 🛑 **求职底线智能熔断**：本地 0-Token 敏感词排查 + 大模型深度语义研判，精准识别隐藏外包、长期驻场、单休与薪资倒挂，自动体面婉拒并拉黑止损。
- 🔎 **手账搜索与四 Tab 岗位复盘**：探路手账支持多关键词实时模糊搜索；点击卡片可查看「初筛摘要 / 岗位描述 / 深度分析 / 沟通历程」四 Tab 详情，深度分析仅在点击对应 Tab 时按需触发并本地缓存。
- 🧠 **端侧多智能体协同（Multi-Agent）**：Scout（侦察）、Evaluator（评估）、Supervisor（风控）、Communicator（破冰与代聊）各司其职。
- 🌸 **专为求职者打造的情绪缓冲**：不只是冰冷的投递工具，更是为你挡在前面、安抚内耗、给出暖心研判评语的治愈搭子。
- 💰 **极致的 Token 成本控制**：内置本地规则过滤器（0-Token 消耗）+ 岗位指纹 MD5 去重缓存，拒绝盲目消耗 API。
- 🛡️ **100% 隐私与纯端侧安全**：无中心化数据服务器，简历、聊天记忆与 API Key 均存储在手机本地加密容器（EncryptedDataStore 与 Room 数据库）。

---

## 🏗️ 系统架构设计 (Clean Architecture & Multi-Agent)

鹿鹿采用高内聚、低耦合的模块化分层架构，各智能体协同运作，由调度中枢与有限状态机（FSM）严格控制生命周期与自愈流程：

```text
app/src/main/java/com/lulu/agent/
├── accessibility/         // 【底层驱动层】DFS节点遍历即时回收 (防OOM)、贝塞尔拟人手势引擎、底栏导航助手
├── dispatcher/            // 【调度中枢层】抢占式双循环调度大脑、有限状态机 (FSM)、广播解耦与事件契约
├── agent/                 // 【多智能体集群】
│   ├── supervisor/        // 🛡️ 安全风控官：验证码拦截、连续失败熔断、场景守卫
│   ├── scout/             // 🔍 感知工兵：页面巡查、卡片几何排版解析、JD 文本清洗
│   ├── evaluator/         // 📊 评估参谋：本地 0-Token 过滤 + DeepSeek 深度契合度研判
│   └── communicator/      // 💬 谈判代表：多轮智能代聊、个性化破冰语、自动发附件简历、外包/压价自动熔断
├── llm/                   // 【认知支撑层】OpenAI 兼容双协议客户端、多轮对话提示词工程、按需深度分析、Token 每日预算熔断
├── floating/              // 【悬浮呈现层】双模态 HUD (灵动胶囊小药丸 + 极客大控制台，实时映射回复与熔断流)
└── data/                  // 【持久化层】Room 数据库 (岗位流转、深度分析缓存、聊天气泡记忆池)、EncryptedDataStore (加密配置)
```

---

## 🖥️ 双模态自适应悬浮交互 (Floating HUD)

- 🟢 **灵动胶囊模式（Capsule）**：贴边自动吸附，以呼吸灯状态静默展示 Agent 当前步骤（巡检消息 / 回复会话 / 检索推荐 / 思考中），手势期间自动开启触摸穿透（FLAG_NOT_TOUCHABLE）。
- 🖥️ **极客控制台模式（Console）**：展开后以打字机流式实时呈现 DeepSeek 的思考链、实时答复日志、熔断警报及系统流水，支持随时挂起或一键急停。

---

## 🚀 极速上手 (Ready to Use)

鹿鹿**无需任何电脑端配置环境**，开箱即用：

1. **下载安装**：前往 [Releases 页面](../../releases) 下载最新版本的 `LuluAgent` APK 安装到 Android 手机（Android 8.0+）。
2. **开启权限**：首次打开应用，根据首页指引开启 **无障碍权限（敲门开路）** 与 **悬浮窗权限（悄悄支招）**。
3. **配置凭证**：点击右上角齿轮「百宝袋」，在「模型 API 配置」中填入服务商的 **API Key、Base URL、模型名和接口协议**（默认 DeepSeek，支持一键连通性测试），并粘贴你的 Markdown 格式简历。
4. **开启探路**：点击主页 **【启动鹿鹿 · 开始工作】**，鹿鹿将自动拉起 Boss 直聘，优先处理所有未读消息，随后自主巡检推荐流并破冰沟通！

---

## 模型 API 配置

支持 OpenAI 兼容的 **Chat Completions**（`/chat/completions`）和 **Responses**（`/responses`）两种协议。岗位评估、破冰话术、深入多轮回复和连通测试均使用当前配置（详情页“深度分析”在默认 DeepSeek 下会自动调用 `deepseek-reasoner`，自定义服务商沿用所填模型）；修改保存后无需重启。升级时保留原有 DeepSeek Key 和默认设置。

| 服务 | Base URL | 模型 | 协议 |
| --- | --- | --- | --- |
| DeepSeek（默认） | `https://api.deepseek.com/` | `deepseek-chat` | Chat Completions |
| OpenAI | `https://api.openai.com/v1/` | 账户可用且支持所选接口与 JSON 输出的模型 ID | Chat Completions 或 Responses |
| 其他兼容服务 | 服务商提供的 HTTPS API 根地址 | 服务商提供的模型 ID | 服务商支持的协议 |

Base URL 应保留服务商要求的路径前缀（例如 `/v1/`），但不要追加 `chat/completions` 或 `responses`，应用会按所选协议拼接。两种协议不会自动互相回退，旧的纯文本 `/completions` 不在支持范围内。

连通测试使用页面当前填写的配置，不会自动保存；返回符合预期的 JSON 才算成功。API Key 在本地加密保存，请求直接发送到配置的服务地址。

日常评估、破冰与代聊仅支持非流式 JSON 对象输出（Chat Completions 使用 `response_format`，Responses 使用 `text.format` 且设置 `store: false`；不支持对应 JSON 输出参数的第三方服务暂不兼容）；详情页“深度分析”则采用非流式纯文本输出，仅在点击对应 Tab 时按需触发并本地缓存。除默认 DeepSeek Chat 外，省略可选的 temperature 参数，以兼容不接受该参数的模型。

**费用限制：** Token 用量按所选协议解析，但费用估算与预算保护仍沿用 DeepSeek 的参考价格，不代表其他服务商的真实账单，也不能保证实际支出不超过显示的预算。

---

## 🗺️ 后续规划路线 (Roadmap)

鹿鹿正在积极持续迭代中，当前进展与后续规划如下：

- [x] **实时消息回复与智能代聊（已上线）**：基于 Room 持久化完整对话记忆，抢占式优先处理未读会话，多轮拟人应答与外包/压价自动熔断。
- [x] **HR 索要简历自动投递（已上线）**：准确识别索要附件简历意图并自动点选发送，配合单会话持久化防重锁防止重复投递。
- [x] **探路手账搜索与四 Tab 详情剖析（已上线）**：支持多关键词实时模糊搜索；详情页支持「初筛摘要 / 岗位描述 / 深度分析 / 沟通历程」四 Tab 切换，深度分析按需点击触发并本地缓存。
- [ ] **E人 / I人 模式分流**：
  - **E人·极速推土机模式**：高效全自动批量打招呼与跟进。
  - **I人·治愈系护航模式**：将高匹配岗位沉淀至每日精选待办清单，提供半自动参谋与多风格话术建议。
- [ ] **面试深度多维分析**：约面成功后，联动公司业务背景、JD 要求与历史沟通线索，智能输出靶向押题与 STAR 答题支架。
- [ ] **针对性简历诊断报告**：根据意向岗位的整体画像，智能评估简历短板并输出优化建议。
- [ ] **多平台适配扩展**：探索接入猎聘、智联招聘等更多求职场景。

---

## ⚠️ 免责声明 (Disclaimer)

1. 本项目仅供 **Android 无障碍技术研究、大模型端侧 Agent 架构探索及个人求职效率提升** 使用，严禁用于任何商业牟利、黑产刷量或恶意滥用行为。
2. 请严格遵守目标招聘平台的服务协议，合理设置投递频率与沟通上限。使用本工具所产生的一切账号风控、限制或连带后果由使用者自行承担，开发者不承担任何直接或连带责任。
3. 本项目为纯端侧应用，所有简历、本地流水及 API Key 均仅保存在用户手机本地，不会向任何未经授权的第三方服务器上传个人隐私。

---

## 🤝 贡献与致谢

欢迎提交 Issue 与 Pull Request，共同完善鹿鹿的自动化能力与治愈体验！

- **LLM Engine**: [DeepSeek](https://www.deepseek.com/)
- **UI Architecture**: Jetpack & Material Components
- **Automation**: Android Accessibility APIs

<div>
  <sub>Made with ❤️ by Developers, for Every Job Hunter. 祝每一位求职者都能早日收获理想 Offer！</sub>
</div>