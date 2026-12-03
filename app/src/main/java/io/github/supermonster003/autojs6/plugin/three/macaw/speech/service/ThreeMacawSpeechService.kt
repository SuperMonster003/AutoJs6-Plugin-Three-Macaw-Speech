package io.github.supermonster003.autojs6.plugin.three.macaw.speech.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.BuildConfig
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.R
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ThreeMacawSpeechContract
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.CancelToken
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.CatalogRules
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.Importer
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.ModelException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.ModelManager
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.OperationCancelledException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.OperationListener
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.OperationResult
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.runtime.SherpaEngines
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.DictationSession
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.SessionTable
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.SpeechOptions
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.WakePower
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.WakeSession
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.speaker.AudioTail
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.speaker.SpeakerRules
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentPreferences
import org.autojs.plugin.common.api.PluginCapabilityKeys
import org.autojs.plugin.common.api.PluginInfo
import org.autojs.plugin.speech.api.ISpeechPlugin
import org.autojs.plugin.speech.api.ISpeechProgressCallback
import org.autojs.plugin.speech.api.ISpeechResidentObserver
import org.autojs.plugin.speech.api.ISpeechSession
import org.autojs.plugin.speech.api.ISpeechSessionCallback
import org.autojs.plugin.speech.api.ISpeechWakeCallback
import org.autojs.plugin.speech.api.SpeechCapabilityKeys
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechLimits
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechResultKeys
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * Capability service for `org.autojs.plugin.SPEECH` (category `speech`, roadmap D21): answers `ISpeechPlugin`.
 * zh-CN: `org.autojs.plugin.SPEECH` (category `speech`, 路线图 D21) 的能力服务: 应答 `ISpeechPlugin`.
 */
class ThreeMacawSpeechService : Service() {

    private val binder by lazy { SpeechPluginBinder(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        StartupTiming.log("Speech service created ${StartupTiming.processMillis()} ms after the process started")
    }

    override fun onBind(intent: Intent?): IBinder {
        StartupTiming.log("Speech service bound ${StartupTiming.processMillis()} ms after the process started")
        return binder
    }

}

/**
 * `ISpeechPlugin` of contract version 1. Model management (roadmap P2.3 / P2.4: `listModels`, `installModel`,
 * `cancelOperation`, `removeModel`, `importModel`, `setDefaultModel`, `refreshCatalog`; long operations run on the
 * model thread and report through `ISpeechProgressCallback`), file recognition and voice activity detection (P3.3, on
 * the calling Binder thread), dictation sessions (P3.2) and wake sessions (P3.4) on [SpeechRuntime], and synthesis to a
 * file (P4.3, [SpeechSynthesis]: an operation on the synthesis thread with progress and cancellation). Contract version 2
 * (roadmap P8.3, D136) adds the speaker calls ([SpeakerRecognition], on the calling Binder thread) and the offline
 * analyses of P8.4 ([SpeechAnalysis]: operations on the analysis thread with progress and cancellation).
 * zh-CN: 契约版本 1 的 `ISpeechPlugin`. 模型管理 (路线图 P2.3 / P2.4: `listModels`, `installModel`, `cancelOperation`, `removeModel`,
 * `importModel`, `setDefaultModel`, `refreshCatalog`; 长操作在模型线程上运行, 经 `ISpeechProgressCallback` 报告), 文件识别与语音活动检测
 * (P3.3, 在调用方 Binder 线程上), 听写会话 (P3.2) 与唤醒会话 (P3.4) 基于 [SpeechRuntime], 以及合成到文件 (P4.3, [SpeechSynthesis]: 在合成线程上
 * 运行的操作, 带进度与取消). 契约版本 2 (路线图 P8.3, D136) 增加说话人调用 ([SpeakerRecognition], 在调用方 Binder 线程上)
 * 与 P8.4 的离线分析 ([SpeechAnalysis]: 在分析线程上运行的操作, 带进度与取消).
 */
internal class SpeechPluginBinder(
    private val context: Context,
    private val requireCallerMicrophone: () -> Unit = {},
) : ISpeechPlugin.Stub() {

    private val manager: ModelManager get() = SpeechModels.get(context)

    private val runtime: SpeechRuntime get() = SpeechRuntime.get(context)

    private val synthesis by lazy { SpeechSynthesis(runtime) }

    private val speakers: SpeakerRecognition get() = SpeakerRecognition.get(context)

    private val analysis: SpeechAnalysis get() = SpeechAnalysis.get(context)

    override fun getInfo(): PluginInfo = context.pluginRuntimeFields().toPluginInfo()

    override fun getCapabilities(): Bundle = SpeechBundles.answer {
        putLong(PluginCapabilityKeys.REQUIRES_HOST_VERSION, ThreeMacawSpeechContract.REQUIRED_HOST_VERSION)
        putInt(SpeechCapabilityKeys.CONTRACT_VERSION, ThreeMacawSpeechContract.CONTRACT_VERSION)
        putInt(SpeechCapabilityKeys.MAX_CONTRACT_VERSION, ThreeMacawSpeechContract.MAX_CONTRACT_VERSION)
        putStringArray(SpeechCapabilityKeys.FEATURES, ThreeMacawSpeechContract.FEATURES.toTypedArray())
        putInt(SpeechCapabilityKeys.CATALOG_VERSION, manager.catalogVersion())
        putString(SpeechCapabilityKeys.ENGINE_NAME, "sherpa-onnx")
        putString(SpeechCapabilityKeys.ENGINE_VERSION, BuildConfig.SHERPA_ONNX_VERSION)
        putBoolean(SpeechCapabilityKeys.MICROPHONE_GRANTED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        putString(SpeechCapabilityKeys.TTS_ENGINE_PACKAGE, context.packageName)
    }

    override fun listModels(query: Bundle?): Bundle = answering {
        checkContract(query)
        val kind = query?.getString(SpeechOptionKeys.KIND)
        if (kind != null && kind !in SpeechContract.KINDS) invalid("kind must be one of ${SpeechContract.KINDS}")
        val language = query?.getString(SpeechOptionKeys.LANGUAGE)
        if (language != null && (language.length > SpeechLimits.MAX_TOKEN_CHARS || !LANGUAGE.matches(language))) invalid("Invalid language tag: $language")
        val installed = if (query?.containsKey(SpeechOptionKeys.INSTALLED) == true) query.getBoolean(SpeechOptionKeys.INSTALLED) else null
        val models = manager.list(kind, language, installed).filter { it.kind in SpeechContract.KINDS }.take(SpeechLimits.MAX_MODELS)
        SpeechBundles.answer { putParcelableArrayList(SpeechResultKeys.MODELS, ArrayList(models.map(SpeechBundles::model))) }
    }

    override fun installModel(request: Bundle?, callback: ISpeechProgressCallback?): Int = throwing {
        checkContract(request)
        val id = scriptModelId(request)
        val name = manager.entry(id)?.name ?: id
        manager.install(
            modelId = id,
            acceptLicense = request?.getBoolean(SpeechOptionKeys.ACCEPT_LICENSE, false) == true,
            listener = listener(callback),
            title = context.getString(R.string.notification_model_download_title, name),
        )
    }

    override fun cancelOperation(opId: Int) {
        manager.cancel(opId)
        synthesis.cancel(opId)
        analysis.cancel(opId)
        SpeechRuntime.existing?.prepares?.cancel(opId)
    }

    override fun removeModel(request: Bundle?): Bundle = answering {
        checkContract(request)
        val id = scriptModelId(request)
        val removed = manager.remove(id)
        if (removed) runtime.engines.evict(id)
        SpeechBundles.answer { putBoolean(SpeechResultKeys.REMOVED, removed) }
    }

    /** Blocks the calling Binder thread until the file is recognized (the host calls it from its IO dispatcher). zh-CN: 阻塞调用方 Binder 线程直到识别完成. */
    override fun recognizeFile(audio: ParcelFileDescriptor?, options: Bundle?): Bundle = answering {
        val request = SpeechOptions.recognize(options?.let(::BundleOptionSource))
        val source = audio ?: throw SpeechException(SpeechErrorCodes.IO_FAILED, "An audio descriptor is required")
        SpeechBundles.transcript(runtime.recognizeFile(source, request))
    }

    override fun detectVoice(audio: ParcelFileDescriptor?, options: Bundle?): Bundle = answering {
        val request = SpeechOptions.vad(options?.let(::BundleOptionSource))
        val source = audio ?: throw SpeechException(SpeechErrorCodes.IO_FAILED, "An audio descriptor is required")
        SpeechBundles.voiceActivity(runtime.detectVoice(source, request))
    }

    /**
     * Opens a dictation session at once (roadmap D30): options, permission, model and admission are checked here and
     * thrown as `CODE: detail`; the model loads on the plugin's loader thread and `ready` follows.
     * zh-CN: 立即打开听写会话 (路线图 D30): 选项, 权限, 模型与准入在此检查并以 `CODE: detail` 抛出; 模型在插件的加载线程上加载, 随后发出 `ready`.
     */
    override fun openSession(options: Bundle?, callback: ISpeechSessionCallback?): ISpeechSession = throwing {
        StartupTiming.log("openSession received")
        dictation(options, callback, null)
    }

    /**
     * A dictation of the plugin's own entries (the digital assistant, the voice input sheet, the recognition service, the
     * tryout screen): as [openSession], with the takeover of a wake session (roadmap D57) and the foreground service and
     * attribution of [local]. Throws `CODE: detail` like the contract call.
     * zh-CN: 插件自己入口 (数字助理, 语音输入弹层, 识别服务, 试听试说页) 的听写: 与 [openSession] 相同, 另按 [local] 接管唤醒会话 (路线图 D57) 并决定前台
     * 服务与录音归属. 与契约调用一样以 `CODE: detail` 抛出.
     */
    fun openLocalSession(options: Bundle?, callback: ISpeechSessionCallback?, local: LocalSession): ISpeechSession = throwing { dictation(options, callback, local) }

    private fun dictation(options: Bundle?, callback: ISpeechSessionCallback?, local: LocalSession?): ISpeechSession {
        val checks = StartupTiming.Checks()
        val listen = SpeechOptions.listen(options?.let(::BundleOptionSource))
        val listener = callback ?: invalid("A session callback is required")
        val created = SpeechRuntime.existing == null
        runtime.also { checks.runtime(created) }
        if (!listen.isExternal) {
            requireCallerMicrophone()
            runtime.requireMicrophone()
        }
        val model = runtime.resolve(SpeechContract.KIND_ASR, listen.model)
        checks.resolved()
        val warnings = runtime.warnings(model, listen.language, listen.hotwords)
        val keep = keepLoaded(listen.keepLoaded)
        val reason = if (local != null) SessionTable.REASON_PLUGIN else SessionTable.REASON_LISTEN
        val slot = reserveSlot(keep) { runtime.sessions.reserve(Binder.getCallingUid(), microphone = !listen.isExternal, takeover = local?.takeover == true, reason = reason) }
        checks.log("Dictation")
        try {
            val id = runtime.nextId(if (listen.isExternal) "external" else "listen")
            // The plugin's own entries map `MICROPHONE_BUSY` to their texts (roadmap D272). zh-CN: 插件自己的入口把 `MICROPHONE_BUSY` 映射为各自的文案 (路线图 D272).
            val version = if (local != null) SpeechContract.CALL_VERSION_3 else listen.callVersion
            return DictationBinder(runtime, slot, listener, listen.isExternal, local?.foreground != false, local?.attribution, local?.recording, keep, requestVersion = version) { events ->
                DictationSession(id, listen, events)
            }.also { it.open(model, warnings) }
        } catch (t: Throwable) {
            runtime.sessions.release(slot)
            keep?.ticket?.cancel()
            throw t
        }
    }

    /**
     * The place of a `keepLoaded` lease (roadmap P11.2.2, D203), taken before the session opens so that a caller at its
     * lease limit fails with `LIMIT_EXCEEDED` at once; null without `keepLoaded`.
     * zh-CN: `keepLoaded` 租约的位置 (路线图 P11.2.2, D203), 在会话打开之前占用, 使已达租约上限的调用方立即以 `LIMIT_EXCEEDED` 失败; 没有
     * `keepLoaded` 时为 null.
     */
    private fun keepLoaded(minutes: Int?): KeepLoaded? = minutes?.let { KeepLoaded(runtime.leases.reserve(Binder.getCallingUid()), it) }

    /** Reserves the session slot, giving the place of [keep] back when that fails. zh-CN: 占用会话位置, 失败时归还 [keep] 的位置. */
    private inline fun reserveSlot(keep: KeepLoaded?, reserve: () -> SessionTable.Slot): SessionTable.Slot = try {
        reserve()
    } catch (t: Throwable) {
        keep?.ticket?.cancel()
        throw t
    }

    /**
     * Opens a wake session at once (roadmap D18): the keywords are spelled in the model's tokens here, so a keyword the
     * model cannot spell fails the call with `INVALID_OPTIONS`.
     * zh-CN: 立即打开唤醒会话 (路线图 D18): 关键词在此按模型 token 拼写, 模型无法拼写的关键词使调用以 `INVALID_OPTIONS` 失败.
     */
    override fun openWakeSession(options: Bundle?, callback: ISpeechWakeCallback?, listenCallback: ISpeechSessionCallback?): ISpeechSession = throwing {
        StartupTiming.log("openWakeSession received")
        wake(options, callback, listenCallback, takeover = false)
    }

    /**
     * The wake word test of the tryout screen: as [openWakeSession], taking the microphone over from a wake session of a
     * client (roadmap D57). A wake session opened this way is a takeover itself and is never taken over.
     * zh-CN: 试听试说页的唤醒词试验: 与 [openWakeSession] 相同, 但从客户端的唤醒会话手中接管麦克风 (路线图 D57). 以此方式打开的唤醒会话本身就是接管方,
     * 不会被接管.
     */
    fun openLocalWakeSession(options: Bundle?, callback: ISpeechWakeCallback?): ISpeechSession = throwing { wake(options, callback, null, takeover = true) }

    /**
     * The resident wake word (roadmap P7.4, D72, D75, D76): as [openWakeSession], as the background holder of the session
     * table, which every other microphone session silences until the microphone is free again, and without the microphone
     * foreground service (the resident service is that foreground service itself). Without `thenListen`. [power] is the
     * power saving mode of roadmap P8.1 (D123, D128); [tail] keeps the latest microphone audio for the speaker check of a
     * hit (roadmap P8.3, D139).
     * zh-CN: 常驻唤醒 (路线图 P7.4, D72, D75, D76): 与 [openWakeSession] 相同, 但作为会话表的后台持有者 (其他任何麦克风会话都让它静默, 直到麦克风
     * 再次空闲), 不持有麦克风前台服务 (常驻服务本身就是这个前台服务). 不带 `thenListen`. [power] 是路线图 P8.1 的省电模式 (D123, D128); [tail]
     * 保留最近的麦克风音频, 供命中时的说话人检查使用 (路线图 P8.3, D139).
     */
    fun openResidentWakeSession(options: Bundle?, callback: ISpeechWakeCallback?, power: WakePower = WakePower.OFF, tail: AudioTail? = null): ISpeechSession = throwing {
        wake(options, callback, null, takeover = false, resident = true, power = power, tail = tail)
    }

    private fun wake(
        options: Bundle?,
        callback: ISpeechWakeCallback?,
        listenCallback: ISpeechSessionCallback?,
        takeover: Boolean,
        resident: Boolean = false,
        power: WakePower = WakePower.OFF,
        tail: AudioTail? = null,
    ): ISpeechSession {
        val wake = SpeechOptions.wake(options?.let(::BundleOptionSource))
        val listener = callback ?: invalid("A wake callback is required")
        val listen = if (wake.thenListen != null) listenCallback ?: invalid("thenListen needs the listen callback") else null
        requireCallerMicrophone()
        runtime.requireMicrophone()
        val keywordModel = runtime.resolve(SpeechContract.KIND_KWS, wake.model)
        val listenModel = wake.thenListen?.let { runtime.resolve(SpeechContract.KIND_ASR, it.model) }
        val buffer = runtime.keywordBuffer(keywordModel, wake.keywords)
        if (resident && wake.thenListen != null) invalid("The resident wake word has no thenListen round")
        val keep = keepLoaded(wake.keepLoaded)
        // Roadmap D190: a script's `background` session queues behind the resident wake word as a background holder.
        val background = resident || wake.background && !takeover
        val reason = if (takeover) SessionTable.REASON_PLUGIN else SessionTable.REASON_WAKE
        val slot = reserveSlot(keep) {
            runtime.sessions.reserve(Binder.getCallingUid(), microphone = true, takeover = takeover, background = background, reason = reason, resident = resident)
        }
        try {
            val id = runtime.nextId(if (resident) "resident" else if (background) "wake-background" else "wake")
            // Roadmap D278 / D279: a background session follows the settings switch unless the options say otherwise; a
            // foreground one yields only when asked; the plugin's own entries never yield.
            // zh-CN: 路线图 D278 / D279: 后台会话按设置开关, 选项另有指定时按选项; 前台会话只在要求时让出; 插件自己的入口从不让出.
            val autoYield = !takeover && (wake.autoYield ?: (background && ResidentPreferences(context).read().autoYield))
            val version = if (takeover) SpeechContract.CALL_VERSION_3 else wake.callVersion
            return WakeBinder(
                runtime, slot, listener, listen,
                foreground = !resident, power = power, tail = tail, keep = keep, requestVersion = version, autoYield = autoYield,
            ) { events, listenEvents ->
                WakeSession(id, wake, events, listenEvents, SherpaEngines.DEFAULT_KEYWORD_THRESHOLD)
            }.also { it.open(keywordModel, buffer, listenModel) }
        } catch (t: Throwable) {
            runtime.sessions.release(slot)
            keep?.ticket?.cancel()
            throw t
        }
    }

    /**
     * Starts a synthesis into the host's staged [output] and answers its operation id at once (roadmap D20, P4.3); the
     * request is checked here and thrown as `CODE: detail`.
     * zh-CN: 开始合成到宿主暂存的 [output] 并立即返回操作 ID (路线图 D20, P4.3); 请求在此检查, 失败以 `CODE: detail` 抛出.
     */
    override fun synthesizeToFile(request: Bundle?, output: ParcelFileDescriptor?, callback: ISpeechProgressCallback?): Int = throwing {
        synthesis.start(request, output, callback)
    }

    /**
     * The host owns [archive] and closes it after the call; the operation reads a duplicate into a private copy first.
     * zh-CN: [archive] 归宿主所有并在调用后关闭; 操作先读取其副本描述符并复制到私有文件.
     */
    override fun importModel(archive: ParcelFileDescriptor?, request: Bundle?, callback: ISpeechProgressCallback?): Int = throwing {
        checkContract(request)
        val source = archive?.dup() ?: invalid("An archive descriptor is required")
        val importRequest = Importer.Request(
            modelId = request?.getString(SpeechOptionKeys.MODEL)?.also { if (it.length > SpeechLimits.MAX_TOKEN_CHARS) invalid("model id is too long") },
            kind = request?.getString(SpeechOptionKeys.KIND),
            modelType = request?.getString(SpeechOptionKeys.MODEL_TYPE),
            name = request?.getString(SpeechOptionKeys.NAME),
            languages = request?.getStringArray(SpeechOptionKeys.LANGUAGES)?.toList().orEmpty(),
            acceptLicense = request?.getBoolean(SpeechOptionKeys.ACCEPT_LICENSE, false) == true,
        )
        val copy = File(SpeechModels.importDirectory(context), "${UUID.randomUUID()}.archive")
        try {
            manager.importArchive(
                archive = copy,
                request = importRequest,
                title = context.getString(R.string.notification_model_import_title),
                listener = listener(callback),
                prepare = { cancel, progress -> copyDescriptor(source, copy, cancel, progress) },
                totalBytes = source.statSize,
                cleanup = { runCatching { source.close() } },
            )
        } catch (e: RuntimeException) {
            runCatching { source.close() }
            throw e
        }
    }

    override fun setDefaultModel(request: Bundle?): Bundle = answering {
        checkContract(request)
        val kind = request?.getString(SpeechOptionKeys.KIND)
        if (kind != null && kind !in SpeechContract.KINDS) invalid("kind must be one of ${SpeechContract.KINDS}")
        val entry = manager.setDefault(scriptModelId(request), kind)
        SpeechBundles.answer { putBundle(SpeechResultKeys.MODEL, SpeechBundles.model(entry)) }
    }

    override fun refreshCatalog(callback: ISpeechProgressCallback?): Int = throwing {
        manager.refreshCatalog(context.getString(R.string.notification_catalog_refresh_title), listener(callback))
    }

    // Contract version 2: speakers (roadmap P8.3, D132 - D135). Answers and failures carry version 2; the host owns the
    // descriptors and closes them after the call.

    /** Blocks the calling Binder thread until every recording is embedded and stored. zh-CN: 阻塞调用方 Binder 线程直到所有录音都已提取并保存. */
    override fun enrollSpeaker(audio: Array<out ParcelFileDescriptor?>?, options: Bundle?): Bundle = answering(SpeechContract.CALL_VERSION_2) {
        checkContract(options, SpeechContract.CALL_VERSION_2)
        val descriptors = audio.orEmpty()
        SpeakerRules.recordings(descriptors.size)
        val labels = options?.getStringArray(SpeechOptionKeys.DISPLAY_NAMES)
        val recordings = descriptors.mapIndexed { index, descriptor ->
            SpeakerRecognition.Recording.Descriptor(
                descriptor ?: throw SpeechException(SpeechErrorCodes.IO_FAILED, "Audio descriptor ${index + 1} is missing"),
                label(labels?.getOrNull(index), "Recording ${index + 1}"),
            )
        }
        val model = options?.getString(SpeechOptionKeys.MODEL)?.also { if (it.isEmpty() || it.length > SpeechLimits.MAX_TOKEN_CHARS) invalid("Invalid model id") }
        val replace = options?.getBoolean(SpeechOptionKeys.REPLACE, false) == true
        SpeechBundles.enrollment(speakers.enroll(options?.getString(SpeechOptionKeys.NAME).orEmpty(), recordings, replace, model))
    }

    override fun verifySpeaker(audio: ParcelFileDescriptor?, options: Bundle?): Bundle = answering(SpeechContract.CALL_VERSION_2) {
        checkContract(options, SpeechContract.CALL_VERSION_2)
        val recording = recording(audio, options)
        SpeechBundles.speakerMatch(speakers.verify(options?.getString(SpeechOptionKeys.NAME).orEmpty(), recording, threshold(options)), identify = false)
    }

    override fun identifySpeaker(audio: ParcelFileDescriptor?, options: Bundle?): Bundle = answering(SpeechContract.CALL_VERSION_2) {
        checkContract(options, SpeechContract.CALL_VERSION_2)
        val topK = if (options?.containsKey(SpeechOptionKeys.TOP_K) == true) options.getInt(SpeechOptionKeys.TOP_K, 0) else null
        SpeechBundles.speakerMatch(speakers.identify(recording(audio, options), threshold(options), topK), identify = true)
    }

    override fun listSpeakers(query: Bundle?): Bundle = answering(SpeechContract.CALL_VERSION_2) {
        checkContract(query, SpeechContract.CALL_VERSION_2)
        SpeechBundles.speakers(speakers.list())
    }

    override fun removeSpeaker(request: Bundle?): Bundle = answering(SpeechContract.CALL_VERSION_2) {
        checkContract(request, SpeechContract.CALL_VERSION_2)
        val removed = speakers.remove(request?.getString(SpeechOptionKeys.NAME).orEmpty())
        SpeechBundles.answer(SpeechContract.CALL_VERSION_2) { putBoolean(SpeechResultKeys.REMOVED, removed) }
    }

    // Contract version 2: the offline analyses (roadmap P8.4, D146 - D151), operations answered with version 2.

    override fun diarizeFile(audio: ParcelFileDescriptor?, options: Bundle?, callback: ISpeechProgressCallback?): Int = throwing {
        analysis.startDiarize(audio, options, callback)
    }

    override fun detectLanguage(audio: ParcelFileDescriptor?, options: Bundle?, callback: ISpeechProgressCallback?): Int = throwing {
        analysis.startLanguage(audio, options, callback)
    }

    override fun tagAudio(audio: ParcelFileDescriptor?, options: Bundle?, callback: ISpeechProgressCallback?): Int = throwing {
        analysis.startTag(audio, options, callback)
    }

    // Contract version 3 (roadmap P11, D183 - D195): leases and the resident wake words, the answers carrying version 3.
    // The leases (feature speechPrepare) are implemented since P11.2 ([SpeechPrepare], [EngineLeases], keepLoaded of the
    // sessions), the resident wake words (speechResident) since P11.3.4 and the background wake sessions
    // (speechBackgroundWake, `background` of openWakeSession) since P11.4.1 (D190, D228, D229).
    // zh-CN: 契约版本 3 (路线图 P11, D183 - D195): 租约与常驻唤醒词, 应答带版本 3. 租约 (功能 speechPrepare) 自 P11.2 起实现 ([SpeechPrepare],
    // [EngineLeases], 会话的 keepLoaded), 常驻唤醒词 (speechResident) 自 P11.3.4 起, 后台唤醒会话 (speechBackgroundWake, openWakeSession 的
    // `background`) 自 P11.4.1 起 (D190, D228, D229).

    /**
     * Starts a prepare of the calling uid (roadmap P11.2.1, D203) and answers its operation id at once; see [SpeechPrepare].
     * zh-CN: 开始调用方 uid 的预热 (路线图 P11.2.1, D203) 并立即返回操作 ID; 见 [SpeechPrepare].
     */
    override fun prepare(request: Bundle?, callback: ISpeechProgressCallback?): Int = throwing {
        checkContract(request, SpeechContract.CALL_VERSION_3)
        runtime.prepares.start(request, callback, Binder.getCallingUid())
    }

    /**
     * Ends a lease of the calling uid (a prepare's or a `keepLoaded` session's); `LEASE_NOT_FOUND` when the caller does
     * not hold it (released, expired, of another caller, or of an earlier plugin process). The runtime is not created for
     * this: without one no lease exists.
     * zh-CN: 结束调用方 uid 的一个租约 (预热或 `keepLoaded` 会话的); 调用方不持有它 (已归还, 已到期, 属于其他调用方或此前的插件进程) 时为
     * `LEASE_NOT_FOUND`. 不为此创建运行时: 没有运行时就没有租约.
     */
    override fun release(request: Bundle?): Bundle = answering(SpeechContract.CALL_VERSION_3) {
        checkContract(request, SpeechContract.CALL_VERSION_3)
        val leaseId = request?.getString(SpeechOptionKeys.LEASE_ID)?.takeIf { it.isNotEmpty() && it.length <= SpeechLimits.MAX_TOKEN_CHARS }
            ?: invalid("leaseId is required")
        if (SpeechRuntime.existing?.leases?.release(leaseId, Binder.getCallingUid()) != true) {
            throw SpeechException(SpeechErrorCodes.LEASE_NOT_FOUND, "The caller holds no lease $leaseId")
        }
        SpeechBundles.answer(SpeechContract.CALL_VERSION_3)
    }

    // The resident wake words (feature speechResident) since P11.3.4: see [SpeechResidentCalls].
    // zh-CN: 常驻唤醒词 (功能 speechResident) 自 P11.3.4 起实现: 见 [SpeechResidentCalls].

    override fun getResident(query: Bundle?): Bundle = residentCall(query) { residentCalls.get() }

    override fun setResident(config: Bundle?): Bundle = residentCall(config) { residentCalls.set(config) }

    override fun setResidentEnabled(request: Bundle?): Bundle = residentCall(request) { residentCalls.setEnabled(request) }

    /** Roadmap P15.4.3 (D277): a script's pause of the resident wake words. zh-CN: 路线图 P15.4.3 (D277): 脚本对常驻唤醒词的暂停. */
    override fun setResidentPaused(request: Bundle?): Bundle = residentCall(request) { residentCalls.setPaused(request) }

    override fun registerResidentObserver(request: Bundle?, observer: ISpeechResidentObserver?): Bundle = residentCall(request) { residentCalls.register(observer) }

    /** An unknown observer is no error. zh-CN: 未知观察者不报错. */
    override fun unregisterResidentObserver(observer: ISpeechResidentObserver?) = residentCalls.unregister(observer)

    private val residentCalls by lazy { SpeechResidentCalls(context) }

    private inline fun residentCall(request: Bundle?, block: () -> Bundle): Bundle = answering(SpeechContract.CALL_VERSION_3) {
        checkContract(request, SpeechContract.CALL_VERSION_3)
        block()
    }

    private fun recording(audio: ParcelFileDescriptor?, options: Bundle?): SpeakerRecognition.Recording.Descriptor = SpeakerRecognition.Recording.Descriptor(
        audio ?: throw SpeechException(SpeechErrorCodes.IO_FAILED, "An audio descriptor is required"),
        label(options?.getString(SpeechOptionKeys.DISPLAY_NAME), "The recording"),
    )

    /**
     * A file name of the host for messages: one line, at most [SpeechLimits.MAX_TOKEN_CHARS] characters.
     * zh-CN: 用于消息的宿主文件名: 单行, 至多 [SpeechLimits.MAX_TOKEN_CHARS] 个字符.
     */
    private fun label(name: String?, fallback: String): String =
        name?.takeIf { it.isNotBlank() && it.none(Char::isISOControl) }?.take(SpeechLimits.MAX_TOKEN_CHARS) ?: fallback

    /**
     * `threshold`: a Double from the host, any number from a direct caller; null when absent.
     * zh-CN: `threshold`: 宿主传 Double, 直接调用方可传任意数字; 缺省为 null.
     */
    private fun threshold(options: Bundle?): Double? {
        if (options == null || !options.containsKey(SpeechOptionKeys.THRESHOLD)) return null
        @Suppress("DEPRECATION")
        return (options.get(SpeechOptionKeys.THRESHOLD) as? Number)?.toDouble() ?: invalid("threshold must be a number")
    }

    private fun copyDescriptor(source: ParcelFileDescriptor, target: File, cancel: CancelToken, progress: (Long) -> Unit) {
        target.parentFile?.mkdirs()
        source.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        cancel.throwIfCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        total += read
                        if (total > CatalogRules.MAX_INSTALL_BYTES) throw ModelException(SpeechErrorCodes.LIMIT_EXCEEDED, "The archive exceeds ${CatalogRules.MAX_INSTALL_BYTES} bytes")
                        progress(total)
                    }
                    output.fd.sync()
                }
            }
        }
    }

    private fun listener(callback: ISpeechProgressCallback?): OperationListener = object : OperationListener {
        override fun onProgress(opId: Int, done: Long, total: Long) {
            runCatching { callback?.onProgress(opId, done, total) }
        }

        override fun onCompleted(opId: Int, result: OperationResult) {
            val bundle = when (result) {
                is OperationResult.Model -> SpeechBundles.answer { putBundle(SpeechResultKeys.MODEL, SpeechBundles.model(result.entry)) }
                is OperationResult.Catalog -> SpeechBundles.answer {
                    putInt(SpeechResultKeys.CATALOG_VERSION, result.catalogVersion)
                    putBoolean(SpeechResultKeys.UPDATED, result.updated)
                }
                // Only the settings screen recycles; the contract has no such call. zh-CN: 只有设置页会回收; 契约没有此调用.
                is OperationResult.Recycled -> SpeechBundles.answer {}
            }
            runCatching { callback?.onCompleted(opId, bundle) }
        }

        override fun onFailed(opId: Int, error: ModelException) {
            val failure = if (error is OperationCancelledException) SpeechBundles.failure(SpeechErrorCodes.SESSION_CANCELLED, error.message) else SpeechBundles.failure(error)
            runCatching { callback?.onFailed(opId, failure) }
        }
    }

    private fun modelId(request: Bundle?): String {
        val id = request?.getString(SpeechOptionKeys.MODEL) ?: invalid("model is required")
        if (id.isEmpty() || id.length > SpeechLimits.MAX_TOKEN_CHARS) invalid("Invalid model id")
        return id
    }

    /**
     * A model id of a kind the host contract knows: catalog kinds the host lacks (`punct` since roadmap D104) are managed on
     * the plugin's screens only and never reach a script, so their ids answer `MODEL_MISSING` like unknown ones.
     * zh-CN: 宿主契约认识的类别的模型 ID: 宿主没有的目录类别 (路线图 D104 起的 `punct`) 只在插件界面管理, 不会交给脚本, 因此其 ID 与未知 ID
     * 一样返回 `MODEL_MISSING`.
     */
    private fun scriptModelId(request: Bundle?): String {
        val id = modelId(request)
        val kind = manager.entry(id)?.kind
        if (kind != null && kind !in SpeechContract.KINDS) throw ModelException(SpeechErrorCodes.MODEL_MISSING, "Model $id is not available to scripts")
        return id
    }

    /**
     * Requests of a contract version the plugin does not answer (`SpeechContract` rules), or older than the call's
     * [minimum] version, are refused (roadmap D136).
     * zh-CN: 拒绝插件不应答的契约版本的请求 (`SpeechContract` 规则), 以及早于该调用 [minimum] 版本的请求 (路线图 D136).
     */
    private fun checkContract(request: Bundle?, minimum: Int = SpeechContract.CALL_VERSION_1) {
        if (request == null || !request.containsKey(SpeechContract.KEY_CONTRACT_VERSION)) return
        val version = request.getInt(SpeechContract.KEY_CONTRACT_VERSION)
        if (!SpeechContract.supportsContractVersion(version) || version < minimum) {
            throw ModelException(SpeechErrorCodes.PLUGIN_INCOMPATIBLE, "Unsupported speech contract version $version")
        }
    }

    private fun invalid(message: String): Nothing = throw ModelException(SpeechErrorCodes.INVALID_OPTIONS, message)

    private inline fun answering(version: Int = SpeechContract.CALL_VERSION_1, block: () -> Bundle): Bundle = try {
        block()
    } catch (e: SpeechException) {
        SpeechBundles.failure(e, version)
    } catch (e: RuntimeException) {
        SpeechBundles.failure(SpeechErrorCodes.INTERNAL, e.message ?: e.javaClass.simpleName, version)
    }

    private inline fun <T> throwing(block: () -> T): T = try {
        block()
    } catch (e: SpeechException) {
        throw SpeechBundles.thrown(e)
    }

    private companion object {
        val LANGUAGE = Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")
    }
}
