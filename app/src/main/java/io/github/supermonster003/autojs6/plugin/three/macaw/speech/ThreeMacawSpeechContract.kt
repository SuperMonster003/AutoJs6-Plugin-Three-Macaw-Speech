package io.github.supermonster003.autojs6.plugin.three.macaw.speech

/**
 * Identity and protocol constants of the plugin (roadmap 5.5).
 *
 * The capability action, category, Binder descriptor and capability keys live here only until the host contract module
 * `plugin-api/speech-api` exists (roadmap P1.1, D21); P1.1 replaces them with the contract constants so the host and the
 * plugin cannot drift apart.
 *
 * zh-CN: 插件的身份与协议常量 (路线图 5.5). 能力服务的 action, category, Binder 描述符与能力键只在宿主契约模块
 * `plugin-api/speech-api` 落地 (路线图 P1.1, D21) 之前暂存于此; P1.1 改用契约常量, 避免宿主与插件两侧漂移.
 */
internal object ThreeMacawSpeechContract {

    const val PLUGIN_ID = "three-macaw-speech"
    const val ENGINE = "speech"
    const val VARIANT = "default"

    /** Plugin Center identity service (roadmap 5.5). zh-CN: 插件中心身份服务 (路线图 5.5). */
    const val INFO_ACTION = "org.autojs.plugin.INFO"
    const val INFO_CATEGORY = PLUGIN_ID

    /** Capability service discovery (roadmap D21). zh-CN: 能力服务的发现 action 与 category (路线图 D21). */
    const val SERVICE_ACTION = "org.autojs.plugin.SPEECH"
    const val SERVICE_CATEGORY = "speech"

    /** Descriptor of the future `ISpeechPlugin` (roadmap appendix C.1). zh-CN: 未来 `ISpeechPlugin` 的描述符 (附录 C.1). */
    const val CAPABILITY_DESCRIPTOR = "org.autojs.plugin.speech.api.ISpeechPlugin"

    /**
     * Minimum host build (roadmap D28, written in P6.4): the first host build with every speech change of the host, up to
     * commit 11f75efbe (`VERSION_BUILD` 3804 + 1652), equal to `SpeechPluginIds.REQUIRED_HOST_VERSION_CODE` of the staged
     * contract and mirrored by `plugin_requires_host_version` in `app/build.gradle.kts` (the P1.3 temporary value was 5451).
     * zh-CN: 最低宿主构建号 (路线图 D28, P6.4 回填): 含宿主全部 speech 改动 (至提交 11f75efbe) 的首个宿主构建 (`VERSION_BUILD` 3804 + 1652),
     * 与暂存契约的 `SpeechPluginIds.REQUIRED_HOST_VERSION_CODE` 相同, 并与 `app/build.gradle.kts` 中的 `plugin_requires_host_version`
     * 一致 (P1.3 临时值为 5451).
     */
    const val REQUIRED_HOST_VERSION = 5456L

    /**
     * The base speech contract version (roadmap D21 / D28), advertised as `speechContractVersion`: it stays 1, the only
     * value hosts before contract version 2 accept, while [MAX_CONTRACT_VERSION] tells newer hosts what else this build
     * answers (roadmap D136).
     * zh-CN: 基础语音契约版本 (路线图 D21 / D28), 以 `speechContractVersion` 声明: 保持为 1, 这是契约版本 2 之前的宿主唯一接受的值;
     * [MAX_CONTRACT_VERSION] 告诉较新的宿主本构建还能应答什么 (路线图 D136).
     */
    const val CONTRACT_VERSION = 1

    /**
     * The highest contract version this build answers, advertised as `speechMaxContractVersion` (roadmap D136): the
     * speaker calls of version 2 (P8.3) and the calls of version 3 (P11.1, D183 - D195), which this build refuses with
     * `FEATURE_UNAVAILABLE` until it declares their features. Answers carry the version of their request.
     * zh-CN: 本构建应答的最高契约版本, 以 `speechMaxContractVersion` 声明 (路线图 D136): 版本 2 的说话人调用 (P8.3) 与版本 3 的调用 (P11.1,
     * D183 - D195); 在声明其功能之前, 本构建以 `FEATURE_UNAVAILABLE` 拒绝后者. 应答带其请求的版本.
     */
    const val MAX_CONTRACT_VERSION = 3

    /**
     * Capability keys of roadmap D28; P1.1 moves them to `SpeechCapabilityKeys`.
     * zh-CN: 路线图 D28 的能力键; P1.1 将其移入 `SpeechCapabilityKeys`.
     */
    const val CAPABILITY_CONTRACT_VERSION = "speechContractVersion"
    const val CAPABILITY_FEATURES = "speechFeatures"
    const val CAPABILITY_CATALOG_VERSION = "speechCatalogVersion"

    /**
     * Optional features this build implements: model management (`models`: install, import, remove, default model and
     * catalog refresh, roadmap P2.3 / P2.4), file and external PCM recognition (`asr`), microphone dictation
     * (`asrStreaming`), voice activity detection (`vad`), wake sessions (`kws`, roadmap P3), synthesis to a file (`tts`),
     * the system TTS engine (`ttsSystemEngine`, roadmap P4) and audio files beyond WAV (`audioDecode`, roadmap D84: the
     * host passes such files only to a plugin that declares it); the host never relies on a feature that is not advertised.
     * zh-CN: 本构建实现的可选功能: 模型管理 (`models`: 安装, 导入, 删除, 默认模型与目录刷新, 路线图 P2.3 / P2.4), 文件与外部 PCM 识别 (`asr`),
     * 麦克风听写 (`asrStreaming`), 语音活动检测 (`vad`), 唤醒会话 (`kws`, 路线图 P3), 合成到文件 (`tts`), 系统 TTS 引擎 (`ttsSystemEngine`, 路线图 P4)
     * 与 WAV 以外的音频文件 (`audioDecode`, 路线图 D84: 宿主只把这类文件交给声明了它的插件); 宿主不会依赖未声明的功能.
     * Contract version 2 adds `speaker` (roadmap P8.3: enroll, verify, identify, list, remove) and the offline analyses
     * `diarization`, `languageId` and `audioTagging` (roadmap P8.4), which a host counts only when it agreed on version 2.
     * zh-CN: 契约版本 2 增加 `speaker` (路线图 P8.3: 注册, 验证, 辨认, 列出, 删除) 与离线分析 `diarization`, `languageId`, `audioTagging`
     * (路线图 P8.4), 宿主只在商定版本 2 时才计入.
     * Contract version 3 adds `speechPrepare` (roadmap P11.2, D193: `prepare`, `release` and `keepLoaded` of the listen
     * and wake sessions), `speechResident` (roadmap P11.3.4: the resident wake words and their hits for scripts) and
     * `speechBackgroundWake` (roadmap P11.4.1, D190: `background` of the wake sessions, with their paused and resumed
     * events), which a host counts only when it agreed on version 3. `speechTimestamps` (roadmap P15.3.3, D263: the
     * option `timestamps` of `recognizeFile`, `openSession` and `thenListen`, giving the segments and finals their word
     * times) joined version 3 before its first release; the host sends the option only to a plugin that lists it.
     * `speechPause` (roadmap P15.4.3, D275, D277: `pause()` / `resume()` of the wake sessions and of the resident wake words)
     * and `speechAutoYield` (roadmap P15.4.4, D278, D279: the option and switch `autoYield`) joined version 3 in 1.7.0.
     * zh-CN: 契约版本 3 增加 `speechPrepare` (路线图 P11.2, D193: `prepare`, `release` 与听写 / 唤醒会话的 `keepLoaded`), `speechResident`
     * (路线图 P11.3.4: 供脚本使用的常驻唤醒词及其命中) 与 `speechBackgroundWake` (路线图 P11.4.1, D190: 唤醒会话的 `background` 及其 paused /
     * resumed 事件), 宿主只在商定版本 3 时才计入. `speechTimestamps` (路线图 P15.3.3, D263: `recognizeFile`, `openSession` 与 `thenListen` 的选项
     * `timestamps`, 为各段与 `final` 给出字词时间) 在版本 3 首次发布之前加入; 宿主只把该选项发给列出它的插件. `speechPause` (路线图 P15.4.3, D275,
     * D277: 唤醒会话与常驻唤醒词的 `pause()` / `resume()`) 与 `speechAutoYield` (路线图 P15.4.4, D278, D279: 选项与开关 `autoYield`) 于 1.7.0
     * 加入版本 3.
     */
    val FEATURES: List<String> = listOf(
        "models", "asr", "asrStreaming", "vad", "kws", "tts", "ttsSystemEngine", "audioDecode", "speaker", "diarization", "languageId", "audioTagging",
        "speechPrepare", "speechResident", "speechBackgroundWake", "speechTimestamps", "speechPause", "speechAutoYield",
    )

    /**
     * Version of the model catalog bundled in `assets/catalog/catalog-v3.json` (roadmap D28, P2.4, D108, P8.5.2, P15.7.1); `BundledCatalogTest`
     * keeps it equal to the asset. `getCapabilities` reports the catalog in use, which a refresh may advance.
     * zh-CN: `assets/catalog/catalog-v3.json` 中内置模型目录的版本 (路线图 D28, P2.4, D108, P8.5.2, P15.7.1); `BundledCatalogTest` 保证其与资产一致.
     * `getCapabilities` 报告当前使用的目录, 刷新后可能更新.
     */
    const val CATALOG_VERSION = 4

    /** Resource reference of the localized Plugin Center instruction. zh-CN: 插件中心本地化说明的资源引用. */
    const val INSTRUCTION_REFERENCE = "@raw/plugin_instruction"

}
