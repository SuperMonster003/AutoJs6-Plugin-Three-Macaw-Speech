package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable
import android.speech.RecognizerIntent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.MicrophonePermissionActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.ThreeMacawSpeechInfoService
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.ThreeMacawSpeechService
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.trigger.HeadsetTriggerActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.trigger.HeadsetTriggerComponent
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ttsengine.CheckVoiceDataActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ttsengine.GetSampleTextActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ttsengine.ThreeMacawSpeechTtsEngineService
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.voice.VoiceInputActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.voice.VoiceInputComponent
import org.autojs.plugin.common.api.IPluginInfoProvider
import org.autojs.plugin.common.api.PluginActions
import org.autojs.plugin.common.api.PluginCapabilityKeys
import org.autojs.plugin.common.api.PluginInfo
import org.autojs.plugin.speech.api.ISpeechPlugin
import org.autojs.plugin.speech.api.SpeechCapabilityKeys
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechModelKeys
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechPluginActions
import org.autojs.plugin.speech.api.SpeechPluginIds
import org.autojs.plugin.speech.api.SpeechResultKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The host-facing activation and discovery contract against the installed APK (roadmap P0.3, AGENTS 14.2): the Wake
 * activity, discovery of exactly one component per action and category, explicit binding with the expected Binder
 * descriptors, `getInfo()` marshalled through a real Parcel with the transaction code the host uses, the capability
 * Binder's model management answers (roadmap P2.3), repeated bindings, the absent launcher entry and the exported /
 * permission audit.
 *
 * The services run in the plugin's own process, so the calls below use `transact` with explicit Parcels instead of
 * `asInterface`, which would return the local object and skip marshalling.
 *
 * zh-CN: 针对已安装 APK 验证面向宿主的激活与发现契约 (路线图 P0.3, AGENTS 14.2): Wake Activity, 每组 action 与 category 恰好
 * 发现一个组件, 显式绑定与 Binder 描述符, 以宿主使用的事务号经真实 Parcel 编组的 `getInfo()`, 能力 Binder 的模型管理应答 (路线图
 * P2.3), 重复绑定, 不存在的启动器入口, 以及 exported / permission 审查. 服务与测试同进程, 因此下文用显式 Parcel 调用 `transact`, 不用
 * 会直接返回本地对象而跳过编组的 `asInterface`.
 */
@RunWith(AndroidJUnit4::class)
class ThreeMacawSpeechContractTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val packageName: String
        get() = context.packageName

    @Test
    fun wakeActivityFollowsTheHostActivationContract() {
        val metaData = requireNotNull(context.packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA).metaData)
        assertEquals(".WakeActivity", metaData.getString("org.autojs.plugin.WAKE_ACTIVITY"))
        assertEquals(context.getString(R.string.plugin_author), metaData.getString("org.autojs.plugin.info.AUTHOR"))
        assertEquals(16384, metaData.getInt(PluginCapabilityKeys.NATIVE_PAGE_ALIGNMENT, -1))
        // Written by the shared native-alignment plugin from the merged native libraries and the ABI splits.
        assertEquals(BuildConfig.SUPPORTED_ABIS, metaData.getString(PluginCapabilityKeys.SUPPORTED_ABIS))

        val component = ComponentName(packageName, "$packageName.WakeActivity")
        val activityInfo = context.packageManager.getActivityInfo(component, 0)
        assertTrue(activityInfo.exported)
        assertTrue(activityInfo.enabled)
        assertEquals(PLUGIN_PERMISSION, activityInfo.permission)
        assertEquals(android.R.style.Theme_NoDisplay, activityInfo.theme)
        assertTrue(activityInfo.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(activityInfo.flags and ActivityInfo.FLAG_FINISH_ON_TASK_LAUNCH != 0)

        val matches = queryActivities(Intent("org.autojs.plugin.action.WAKE").addCategory(Intent.CATEGORY_DEFAULT).setPackage(packageName))
        assertEquals("the WAKE action resolves exactly one activity", listOf(component.className), matches)
    }

    @Test
    fun theLauncherOpensTheHomeScreenThroughOneAlias() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
        val entries = queryActivities(launcher)
        assertEquals("roadmap P5.5: one enabled launcher alias", 1, entries.size)
        assertTrue(entries.single(), entries.single().startsWith("$packageName.launcher."))
        val home = ComponentName(packageName, "$packageName.ui.home.HomeActivity")
        assertTrue(context.packageManager.getActivityInfo(home, 0).enabled)
        // Each alias keeps its own icon resource, the automatic one included (icon specification section 3).
        val icons = listOf("AdaptiveLightIconAlias", "AdaptiveDarkIconAlias", "AdaptiveAutoIconAlias", "TransparentIconAlias").map { alias ->
            context.packageManager.getActivityInfo(ComponentName(packageName, "$packageName.launcher.$alias"), PackageManager.MATCH_DISABLED_COMPONENTS).icon
        }
        assertEquals(4, icons.toSet().size)
        assertEquals(context.resources.getIdentifier("ic_launcher_system_auto", "mipmap", packageName), icons[2])
    }

    @Test
    fun theVoiceInputAnswersRecognizeSpeechUntilTheSettingTurnsItOff() {
        // Roadmap P5.6 (D41, D43): one activity of the plugin answers ACTION_RECOGNIZE_SPEECH, without a permission.
        val recognize = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).setPackage(packageName)
        val component = VoiceInputComponent.component(context)
        val info = context.packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
        assertTrue(info.exported)
        assertEquals(null, info.permission)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        val before = VoiceInputComponent.isEnabled(context)
        try {
            VoiceInputComponent.setEnabled(context, true)
            assertEquals(listOf(VoiceInputActivity::class.java.name), queryActivities(recognize))
            VoiceInputComponent.setEnabled(context, false)
            assertFalse(VoiceInputComponent.isEnabled(context))
            assertEquals("the settings switch hides the entry from other apps", emptyList<String>(), queryActivities(recognize))
        } finally {
            VoiceInputComponent.setEnabled(context, before)
        }
        assertEquals(before, VoiceInputComponent.isEnabled(context))
    }

    @Test
    fun theHeadsetEntryAnswersVoiceCommandUntilTheSettingTurnsItOff() {
        // Roadmap D65: one activity of the plugin answers VOICE_COMMAND of the Bluetooth service, without a permission.
        val command = Intent(Intent.ACTION_VOICE_COMMAND).setPackage(packageName)
        val info = context.packageManager.getActivityInfo(HeadsetTriggerComponent.component(context), PackageManager.MATCH_DISABLED_COMPONENTS)
        assertTrue(info.exported)
        assertEquals(null, info.permission)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        val before = HeadsetTriggerComponent.isEnabled(context)
        try {
            HeadsetTriggerComponent.setEnabled(context, true)
            assertEquals(listOf(HeadsetTriggerActivity::class.java.name), queryActivities(command))
            HeadsetTriggerComponent.setEnabled(context, false)
            assertFalse(HeadsetTriggerComponent.isEnabled(context))
            assertEquals("the settings switch takes the entry out of the chooser", emptyList<String>(), queryActivities(command))
        } finally {
            HeadsetTriggerComponent.setEnabled(context, before)
        }
        assertEquals(before, HeadsetTriggerComponent.isEnabled(context))
    }

    @Test
    fun infoServiceAnswersTheSpeechIdentity() {
        val serviceInfo = discoverSingleService(PluginActions.INFO, ThreeMacawSpeechContract.INFO_CATEGORY, ThreeMacawSpeechInfoService::class.java.name)
        assertEquals(ThreeMacawSpeechContract.REQUIRED_HOST_VERSION.toString(), serviceInfo.metaData?.get(PluginCapabilityKeys.REQUIRES_HOST_VERSION)?.toString())
        withBoundService(serviceInfo) { binder ->
            assertEquals(IPluginInfoProvider.DESCRIPTOR, binder.interfaceDescriptor)
            val info = transactPluginInfo(binder)
            assertIdentity(info)
            val capabilities = requireNotNull(info.capabilities)
            assertEquals(
                setOf(
                    PluginCapabilityKeys.REQUIRES_HOST_VERSION, ThreeMacawSpeechContract.CAPABILITY_CONTRACT_VERSION,
                    ThreeMacawSpeechContract.CAPABILITY_FEATURES, ThreeMacawSpeechContract.CAPABILITY_CATALOG_VERSION,
                    SpeechCapabilityKeys.MAX_CONTRACT_VERSION,
                ),
                capabilities.keySet(),
            )
            // Roadmap D136: the base version stays 1 for older hosts, the highest answered version is 2.
            assertEquals(ThreeMacawSpeechContract.MAX_CONTRACT_VERSION, capabilities.getInt(SpeechCapabilityKeys.MAX_CONTRACT_VERSION))
            assertEquals(ThreeMacawSpeechContract.REQUIRED_HOST_VERSION, capabilities.getLong(PluginCapabilityKeys.REQUIRES_HOST_VERSION))
            assertEquals(1, capabilities.getInt(ThreeMacawSpeechContract.CAPABILITY_CONTRACT_VERSION))
            // Roadmap P2.3 / P2.4 / P3: model management, recognition, VAD and wake words are advertised, the bundled catalog is version 3 (D108, P8.5.2).
            assertArrayEquals(FEATURES, capabilities.getStringArray(ThreeMacawSpeechContract.CAPABILITY_FEATURES))
            assertEquals(ThreeMacawSpeechContract.CATALOG_VERSION, capabilities.getInt(ThreeMacawSpeechContract.CAPABILITY_CATALOG_VERSION, -1))
        }
    }

    @Test
    fun capabilityServiceAnswersTheSpeechContract() {
        // Discovered with the literals of the staged host contract speech-api.aar (roadmap P1.1).
        val serviceInfo = discoverSingleService(
            SpeechPluginActions.SPEECH, SpeechPluginActions.SERVICE_CATEGORY, ThreeMacawSpeechService::class.java.name,
        )
        assertEquals(SpeechPluginActions.PLUGIN_PERMISSION, serviceInfo.permission)
        assertEquals(SpeechPluginIds.REQUIRED_HOST_VERSION_CODE.toString(), serviceInfo.metaData?.get(PluginCapabilityKeys.REQUIRES_HOST_VERSION)?.toString())
        withBoundService(serviceInfo) { binder ->
            assertEquals(ISpeechPlugin.DESCRIPTOR, binder.interfaceDescriptor)
            // Real Parcels with the transaction codes of the AIDL order (getInfo = 1, getCapabilities = 2, ...).
            val capabilities = requireNotNull(transactBundle(binder, TRANSACTION_GET_CAPABILITIES))
            assertEquals(SpeechContract.CALL_VERSION_1, capabilities.getInt(SpeechContract.KEY_CONTRACT_VERSION))
            assertArrayEquals(FEATURES, capabilities.getStringArray(SpeechCapabilityKeys.FEATURES))
            assertTrue(capabilities.getInt(SpeechCapabilityKeys.CATALOG_VERSION) >= 1)
            assertEquals("sherpa-onnx", capabilities.getString(SpeechCapabilityKeys.ENGINE_NAME))
            assertEquals(BuildConfig.SHERPA_ONNX_VERSION, capabilities.getString(SpeechCapabilityKeys.ENGINE_VERSION))

            val query = Bundle().apply {
                putInt(SpeechContract.KEY_CONTRACT_VERSION, SpeechContract.CALL_VERSION_1)
                putString(SpeechOptionKeys.KIND, SpeechContract.KIND_TTS)
            }
            val answer = requireNotNull(transactBundle(binder, TRANSACTION_LIST_MODELS, query))
            assertFalse(answer.containsKey(SpeechContract.KEY_ERROR_CODE))
            @Suppress("DEPRECATION")
            val models = requireNotNull(answer.getParcelableArrayList<Bundle>(SpeechResultKeys.MODELS))
            assertTrue(models.isNotEmpty())
            models.forEach { model ->
                assertEquals(SpeechContract.KIND_TTS, model.getString(SpeechModelKeys.KIND))
                assertTrue(requireNotNull(model.getString(SpeechModelKeys.ID)).startsWith("tts."))
                assertTrue(model.getLong(SpeechModelKeys.SIZE_BYTES) > 0)
                assertTrue(requireNotNull(model.getBundle(SpeechModelKeys.LICENSE)).containsKey(SpeechModelKeys.LICENSE_SPDX))
                // Extras outside the contract keep their names and types (roadmap D166, D173).
                assertTrue(model.containsKey("updateAvailable"))
                assertTrue(model.getInt("latestVersionCode") >= 1)
            }

            val unknown = Bundle().apply { putString(SpeechOptionKeys.MODEL, "tts.no.such.model") }
            assertEquals(SpeechErrorCodes.MODEL_MISSING, transactBundle(binder, TRANSACTION_REMOVE_MODEL, unknown)?.getString(SpeechContract.KEY_ERROR_CODE))
            // Roadmap P3.3: a missing audio descriptor is answered with IO_FAILED, not refused at the Binder level.
            assertEquals(SpeechErrorCodes.IO_FAILED, transactBundle(binder, TRANSACTION_RECOGNIZE_FILE, null, nullDescriptorFirst = true)?.getString(SpeechContract.KEY_ERROR_CODE))
        }
    }

    @Test
    fun contractVersionThreeAnswersReleaseAndTheResidentCalls() {
        // Roadmap P11.2 / P11.3.4 (D193, D226, D227): this build declares the version 3 features of FEATURES_V3, so release
        // answers (LEASE_NOT_FOUND for a lease the caller does not hold, INVALID_OPTIONS without one) and the resident methods
        // (transactions 25 - 27 of the AIDL order) answer with version 3: getResident the switch and the rules, setResident
        // refuses rules it cannot store and keeps the stored ones, setResidentEnabled needs `enabled`. The test never changes
        // the stored rules and never turns the resident wake word on (a phone keeps its own).
        // zh-CN: 路线图 P11.2 / P11.3.4 (D193, D226, D227): 本构建声明 FEATURES_V3 中的版本 3 功能, 因此 release 照常应答 (调用方不持有的租约为
        // LEASE_NOT_FOUND, 不给租约为 INVALID_OPTIONS), 常驻方法 (AIDL 顺序中的事务 25 - 27) 以版本 3 应答: getResident 给出开关与规则, setResident
        // 拒绝无法保存的规则并保留已存规则, setResidentEnabled 需要 `enabled`. 测试不改动已存规则, 也不打开常驻唤醒 (手机保留自己的设置).
        val serviceInfo = discoverSingleService(
            SpeechPluginActions.SPEECH, SpeechPluginActions.SERVICE_CATEGORY, ThreeMacawSpeechService::class.java.name,
        )
        withBoundService(serviceInfo) { binder ->
            val capabilities = requireNotNull(transactBundle(binder, TRANSACTION_GET_CAPABILITIES))
            val features = requireNotNull(capabilities.getStringArray(SpeechCapabilityKeys.FEATURES)).toSet()
            assertEquals(FEATURES_V3, features.intersect(SpeechContract.FEATURES_V3))
            val request = Bundle().apply { putInt(SpeechContract.KEY_CONTRACT_VERSION, SpeechContract.CALL_VERSION_3) }

            val resident = requireNotNull(transactBundle(binder, TRANSACTION_GET_RESIDENT, request))
            assertFalse(resident.getString(SpeechContract.KEY_ERROR_CODE).toString(), resident.containsKey(SpeechContract.KEY_ERROR_CODE))
            assertEquals(SpeechContract.CALL_VERSION_3, resident.getInt(SpeechContract.KEY_CONTRACT_VERSION))
            assertTrue(resident.containsKey(SpeechResultKeys.ENABLED))
            // Roadmap P15.4.3 / P15.4.4 (D277, D279): the pause of scripts and the switch autoYield.
            assertTrue(resident.containsKey(SpeechResultKeys.PAUSED))
            assertTrue(resident.containsKey(SpeechResultKeys.AUTO_YIELD))
            @Suppress("DEPRECATION")
            val rules = requireNotNull(resident.getParcelableArrayList<Bundle>(SpeechResultKeys.RULES))
            rules.forEach { rule ->
                assertTrue(requireNotNull(rule.getString(SpeechResultKeys.KEYWORD)).isNotEmpty())
                assertTrue(rule.getString(SpeechResultKeys.ACTION) in RESIDENT_ACTIONS)
            }

            val noRules = requireNotNull(transactBundle(binder, TRANSACTION_SET_RESIDENT, request))
            assertEquals(SpeechErrorCodes.INVALID_OPTIONS, noRules.getString(SpeechContract.KEY_ERROR_CODE))
            assertEquals(SpeechContract.CALL_VERSION_3, noRules.getInt(SpeechContract.KEY_CONTRACT_VERSION))
            val eleven = Bundle(request).apply {
                putParcelableArrayList(SpeechOptionKeys.RULES, ArrayList((1..11).map { i -> Bundle().apply { putString(SpeechOptionKeys.KEYWORD, "word $i") } }))
            }
            assertEquals(SpeechErrorCodes.LIMIT_EXCEEDED, transactBundle(binder, TRANSACTION_SET_RESIDENT, eleven)?.getString(SpeechContract.KEY_ERROR_CODE))
            @Suppress("DEPRECATION")
            val kept = requireNotNull(transactBundle(binder, TRANSACTION_GET_RESIDENT, request)?.getParcelableArrayList<Bundle>(SpeechResultKeys.RULES))
            assertEquals(rules.map { it.getString(SpeechResultKeys.KEYWORD) }, kept.map { it.getString(SpeechResultKeys.KEYWORD) })

            val noSwitch = requireNotNull(transactBundle(binder, TRANSACTION_SET_RESIDENT_ENABLED, request))
            assertEquals(SpeechErrorCodes.INVALID_OPTIONS, noSwitch.getString(SpeechContract.KEY_ERROR_CODE))
            if (!resident.getBoolean(SpeechResultKeys.ENABLED)) {
                // Turning off what is off changes nothing (D227). zh-CN: 关闭本已关闭的开关不改变任何状态 (D227).
                val off = requireNotNull(
                    transactBundle(binder, TRANSACTION_SET_RESIDENT_ENABLED, Bundle(request).apply { putBoolean(SpeechOptionKeys.ENABLED, false) }),
                )
                assertFalse(off.containsKey(SpeechContract.KEY_ERROR_CODE))
                assertFalse(off.getBoolean(SpeechResultKeys.ENABLED))
                assertFalse(off.getBoolean(SpeechResultKeys.STARTED))
                assertFalse(off.getBoolean(SpeechResultKeys.RESTART_NEEDED))
            }

            // Roadmap P15.4.3 (D277): setResidentPaused (transaction 30) needs a holder and `paused`; a token of this test holds
            // a pause for a moment and gives it up (in memory only, the switch and the rules stay).
            // zh-CN: 路线图 P15.4.3 (D277): setResidentPaused (事务 30) 需要 holder 与 `paused`; 本测试的令牌短暂持有暂停后放弃 (只在内存中, 开关与规则不变).
            val noHolder = requireNotNull(transactBundle(binder, TRANSACTION_SET_RESIDENT_PAUSED, Bundle(request).apply { putBoolean(SpeechOptionKeys.PAUSED, true) }))
            assertEquals(SpeechErrorCodes.INVALID_OPTIONS, noHolder.getString(SpeechContract.KEY_ERROR_CODE))
            val token = Binder()
            val paused = requireNotNull(
                transactBundle(binder, TRANSACTION_SET_RESIDENT_PAUSED, Bundle(request).apply {
                    putBoolean(SpeechOptionKeys.PAUSED, true)
                    putBinder(SpeechOptionKeys.HOLDER, token)
                }),
            )
            assertFalse(paused.containsKey(SpeechContract.KEY_ERROR_CODE))
            assertTrue(paused.getBoolean(SpeechResultKeys.PAUSED))
            assertTrue(requireNotNull(transactBundle(binder, TRANSACTION_GET_RESIDENT, request)).getBoolean(SpeechResultKeys.PAUSED))
            val freed = requireNotNull(
                transactBundle(binder, TRANSACTION_SET_RESIDENT_PAUSED, Bundle(request).apply {
                    putBoolean(SpeechOptionKeys.PAUSED, false)
                    putBinder(SpeechOptionKeys.HOLDER, token)
                }),
            )
            assertFalse(freed.containsKey(SpeechContract.KEY_ERROR_CODE))
            assertEquals(resident.getBoolean(SpeechResultKeys.PAUSED), freed.getBoolean(SpeechResultKeys.PAUSED))

            val unknown = Bundle(request).apply { putString(SpeechOptionKeys.LEASE_ID, "lease-unknown") }
            val released = requireNotNull(transactBundle(binder, TRANSACTION_RELEASE, unknown))
            assertEquals(SpeechErrorCodes.LEASE_NOT_FOUND, released.getString(SpeechContract.KEY_ERROR_CODE))
            assertEquals(SpeechContract.CALL_VERSION_3, released.getInt(SpeechContract.KEY_CONTRACT_VERSION))
            val missing = requireNotNull(transactBundle(binder, TRANSACTION_RELEASE, request))
            assertEquals(SpeechErrorCodes.INVALID_OPTIONS, missing.getString(SpeechContract.KEY_ERROR_CODE))
        }
    }

    @Test
    fun repeatedBindingsKeepAnsweringTheSameIdentity() {
        val serviceInfo = discoverSingleService(PluginActions.INFO, ThreeMacawSpeechContract.INFO_CATEGORY, ThreeMacawSpeechInfoService::class.java.name)
        val versions = (1..3).map {
            var versionCode = -1L
            withBoundService(serviceInfo) { binder -> versionCode = transactPluginInfo(binder).versionCode }
            versionCode
        }
        assertEquals(1, versions.toSet().size)
        assertTrue(versions.first() > 0)
    }

    @Test
    fun everyExportedComponentRequiresThePluginPermission() {
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS,
        )
        val exported = packageInfo.activities.orEmpty().filter { it.exported }.map { it.name to it.permission } +
            packageInfo.services.orEmpty().filter { it.exported }.map { it.name to it.permission } +
            packageInfo.receivers.orEmpty().filter { it.exported }.map { it.name to it.permission } +
            packageInfo.providers.orEmpty().filter { it.exported }.map { it.name to it.readPermission }
        val (library, rest) = exported.partition { it.first in LIBRARY_COMPONENTS || it.first in DEBUG_COMPONENTS }
        val (screens, rest2) = rest.partition { it.first in screenEntries() || it.first.startsWith("$packageName.launcher.") }
        val (systemTts, rest3) = rest2.partition { it.first in systemTtsComponents() }
        // Roadmap P5.6: the voice input answers any app with the recognized text only; D65: the headset entry answers
        // VOICE_COMMAND by opening the plugin's own sheet (both absent while switched off).
        val (voiceInput, rest4) = rest3.partition { it.first == VoiceInputActivity::class.java.name || it.first == HeadsetTriggerActivity::class.java.name }
        voiceInput.forEach { (name, permission) -> assertEquals("$name is reached by any app", null, permission) }
        // Roadmap P5.7: the digital assistant is bound by the system only (BIND_VOICE_INTERACTION); the recognition
        // service is reached by any app and checks the caller's microphone permission itself.
        val (assistant, rest5) = rest4.partition { it.first in assistantComponents() }
        assertEquals(assistantComponents().keys, assistant.map { it.first }.toSet())
        assistant.forEach { (name, permission) -> assertEquals("$name keeps its protection", assistantComponents().getValue(name), permission) }
        // Roadmap P7.1: the trigger entries the system binds or broadcasts to.
        val (triggers, rest6) = rest5.partition { it.first in triggerComponents() }
        assertEquals(triggerComponents().keys, triggers.map { it.first }.toSet())
        triggers.forEach { (name, permission) -> assertEquals("$name keeps its protection", triggerComponents().getValue(name), permission) }
        // The packaged speech entry for independently signed applications has a normal permission of its own.
        val (packaged, rest7) = rest6.partition { it.first == "$PACKAGE.service.ThreeMacawSpeechPackagedService" }
        // Roadmap D75: the resident wake word service is listed only while its switch is on (a disabled component).
        val (resident, own) = rest7.partition { it.first == "$PACKAGE.resident.ResidentWakeService" }
        resident.forEach { (name, permission) -> assertEquals("$name is queried by the other resident listeners only", PLUGIN_PERMISSION, permission) }
        assertEquals(listOf("$PACKAGE.service.ThreeMacawSpeechPackagedService" to SpeechPluginActions.PACKAGED_PERMISSION), packaged)
        screens.forEach { (name, permission) -> assertEquals("$name only shows the plugin's own screens", null, permission) }
        assertTrue("the home and settings screens and the recognition settings entry are exported", screens.map { it.first }.containsAll(screenEntries()))
        assertEquals(
            setOf(
                "$packageName.WakeActivity", MicrophonePermissionActivity::class.java.name, ThreeMacawSpeechInfoService::class.java.name,
                ThreeMacawSpeechService::class.java.name,
                // Roadmap P7.6.1 (D88): the plugin tool service AutoJs6 binds.
                "$PACKAGE.tool.SpeechToolService",
                // Roadmap P10.1 (D182): the settings transfer provider AutoJs6 queries.
                "$PACKAGE.transfer.SettingsTransferProvider",
            ),
            own.map { it.first }.toSet(),
        )
        own.forEach { (name, permission) -> assertEquals("$name must require the plugin permission", PLUGIN_PERMISSION, permission) }
        // Roadmap P4.2: Android's TextToSpeech binds the engine from the client app and the system settings start its
        // activities, so these four are exported without a permission.
        assertEquals(systemTtsComponents(), systemTts.map { it.first }.toSet())
        systemTts.forEach { (name, permission) -> assertEquals("$name is reached by the system", null, permission) }
        library.forEach { (name, permission) -> assertEquals("$name keeps its system protection", (LIBRARY_COMPONENTS + DEBUG_COMPONENTS).getValue(name), permission) }
        // The debug components exist in a debug build only, each behind DUMP. zh-CN: 调试组件只存在于调试构建, 均受 DUMP 保护.
        assertEquals(
            if (BuildConfig.DEBUG) DEBUG_COMPONENTS.keys else emptySet(),
            library.map { it.first }.filter { it in DEBUG_COMPONENTS }.toSet(),
        )
        assertEquals(
            setOf(
                PLUGIN_PERMISSION, "android.permission.RECORD_AUDIO", "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MICROPHONE", "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
                "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.POST_NOTIFICATIONS",
                "android.permission.SYSTEM_ALERT_WINDOW", "android.permission.FOREGROUND_SERVICE_SPECIAL_USE", "android.permission.RECEIVE_BOOT_COMPLETED",
                // Roadmap D68: the system drops BLUETOOTH (maxSdkVersion 30) from the request on Android 12+.
                "android.permission.BLUETOOTH_CONNECT",
                // Roadmap D111 (P7.8): the file recognition service and its wake lock.
                "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING", "android.permission.WAKE_LOCK",
            ) + (if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) setOf("android.permission.BLUETOOTH") else emptySet()),
            packageInfo.requestedPermissions.orEmpty().toSet() - MERGED_PLATFORM_PERMISSIONS,
        )
        assertTrue("backups stay disabled", context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP == 0)
    }

    private fun assertIdentity(info: PluginInfo) {
        val packageInfo = context.packageManager.getPackageInfo(packageName, 0)
        assertEquals("3-Macaw Speech", info.name)
        assertEquals(context.getString(R.string.app_name), info.name)
        assertEquals(context.getString(R.string.plugin_description), info.description)
        assertEquals(ThreeMacawSpeechContract.INSTRUCTION_REFERENCE, info.instruction)
        assertTrue("the instruction resource exists", context.resources.getIdentifier("plugin_instruction", "raw", packageName) != 0)
        assertEquals("SuperMonster003", info.author)
        assertEquals(ThreeMacawSpeechContract.PLUGIN_ID, info.id)
        assertEquals(context.getString(R.string.plugin_id), info.id)
        assertEquals(ThreeMacawSpeechContract.ENGINE, info.engine)
        assertEquals(ThreeMacawSpeechContract.VARIANT, info.variant)
        assertEquals(packageInfo.versionName, info.versionName)
        assertEquals(packageInfo.versionCodeCompat(), info.versionCode)
        assertEquals(context.getString(R.string.plugin_version_date), info.versionDate)
        // Roadmap D14: the ABIs the plugin is built for, in the split order, whatever split is installed.
        assertArrayEquals(arrayOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"), requireNotNull(info.supportedAbis))
    }

    private fun PackageInfo.versionCodeCompat(): Long = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        @Suppress("DEPRECATION")
        versionCode.toLong()
    }

    /**
     * One `ISpeechPlugin` call answered with a Bundle, marshalled like the generated proxy: an optional typed Bundle
     * argument (after a null descriptor for `recognizeFile`), then the typed Bundle answer.
     * zh-CN: 以 Bundle 应答的单个 `ISpeechPlugin` 调用, 编组方式与生成的代理相同.
     */
    private fun transactBundle(binder: IBinder, code: Int, argument: Bundle? = null, nullDescriptorFirst: Boolean = false): Bundle? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISpeechPlugin.DESCRIPTOR)
            if (nullDescriptorFirst) data.writeInt(0)
            if (code != TRANSACTION_GET_CAPABILITIES) {
                if (argument == null) data.writeInt(0) else {
                    data.writeInt(1)
                    argument.writeToParcel(data, 0)
                }
            }
            assertTrue("transaction $code must be handled", binder.transact(code, data, reply, 0))
            reply.readException()
            return if (reply.readInt() != 0) Bundle.CREATOR.createFromParcel(reply) else null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** `getInfo()` is the first transaction of IPluginInfoProvider. */
    private fun transactPluginInfo(binder: IBinder): PluginInfo {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(IPluginInfoProvider.DESCRIPTOR)
            assertTrue("getInfo() transaction must be handled", binder.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0))
            reply.readException()
            assertTrue("getInfo() must not return null", reply.readInt() != 0)
            return pluginInfoCreator.createFromParcel(reply)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun queryActivities(intent: Intent): List<String> {
        @Suppress("DEPRECATION")
        return context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.name }
    }

    private fun discoverSingleService(action: String, category: String, expectedClassName: String): ServiceInfo {
        val intent = Intent(action).addCategory(category).setPackage(packageName)
        @Suppress("DEPRECATION")
        val matches = context.packageManager.queryIntentServices(intent, PackageManager.GET_META_DATA)
        assertEquals("$action / $category must resolve exactly one service: ${matches.map { it.serviceInfo.name }}", 1, matches.size)
        val serviceInfo = matches.single().serviceInfo
        assertEquals(packageName, serviceInfo.packageName)
        assertEquals(expectedClassName, serviceInfo.name)
        assertTrue("$expectedClassName must be exported", serviceInfo.exported)
        assertTrue("$expectedClassName must be enabled", serviceInfo.enabled)
        assertEquals(PLUGIN_PERMISSION, serviceInfo.permission)
        assertEquals("services run in the plugin's default process", packageName, serviceInfo.processName)
        return serviceInfo
    }

    private fun withBoundService(serviceInfo: ServiceInfo, block: (IBinder) -> Unit) {
        val binderReference = AtomicReference<IBinder>()
        val connected = CountDownLatch(1)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                binderReference.set(service)
                connected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit

            override fun onNullBinding(name: ComponentName) {
                connected.countDown()
            }
        }
        val explicit = Intent().setComponent(ComponentName(serviceInfo.packageName, serviceInfo.name))
        assertTrue("bindService returned false", context.bindService(explicit, connection, Context.BIND_AUTO_CREATE))
        try {
            assertTrue("timed out waiting for ${serviceInfo.name}", connected.await(10, TimeUnit.SECONDS))
            block(requireNotNull(binderReference.get()) { "${serviceInfo.name} returned a null binding" })
        } finally {
            context.unbindService(connection)
        }
    }

    private companion object {
        const val PLUGIN_PERMISSION = "org.autojs.permission.PLUGIN"

        // Transaction codes of ISpeechPlugin in declaration order (the host freezes them in SpeechAidlOrderTest).
        const val TRANSACTION_GET_CAPABILITIES = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_LIST_MODELS = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TRANSACTION_REMOVE_MODEL = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TRANSACTION_RECOGNIZE_FILE = IBinder.FIRST_CALL_TRANSACTION + 6

        // Contract version 3 (roadmap P11.1.2): appended after the 22 transactions of versions 1 and 2, prepare first.
        // zh-CN: 契约版本 3 (路线图 P11.1.2): 追加在版本 1 与 2 的 22 个事务之后, prepare 在前.
        const val TRANSACTION_RELEASE = IBinder.FIRST_CALL_TRANSACTION + 23
        const val TRANSACTION_GET_RESIDENT = IBinder.FIRST_CALL_TRANSACTION + 24
        const val TRANSACTION_SET_RESIDENT = IBinder.FIRST_CALL_TRANSACTION + 25
        const val TRANSACTION_SET_RESIDENT_ENABLED = IBinder.FIRST_CALL_TRANSACTION + 26

        // Appended before the first release of version 3 by roadmap P15.4.3 (D273), after the two observer calls.
        // zh-CN: 路线图 P15.4.3 (D273) 在版本 3 首次发布前追加, 位于两个观察者调用之后.
        const val TRANSACTION_SET_RESIDENT_PAUSED = IBinder.FIRST_CALL_TRANSACTION + 29

        val FEATURES = arrayOf(
            SpeechContract.FEATURE_MODELS, SpeechContract.FEATURE_ASR, SpeechContract.FEATURE_ASR_STREAMING, SpeechContract.FEATURE_VAD, SpeechContract.FEATURE_KWS,
            SpeechContract.FEATURE_TTS, SpeechContract.FEATURE_TTS_SYSTEM_ENGINE,
            // Roadmap D84: appended to the host contract after the staged speech-api AAR.
            "audioDecode",
            // Roadmap P8.3 (D121, D136): contract version 2.
            SpeechContract.FEATURE_SPEAKER,
            // Roadmap P8.4 (D146 - D151): the offline analyses of contract version 2.
            SpeechContract.FEATURE_DIARIZATION, SpeechContract.FEATURE_LANGUAGE_ID, SpeechContract.FEATURE_AUDIO_TAGGING,
            // Roadmap P11.2 (D193): the leases of contract version 3; P11.3.4: the resident wake words of scripts; P11.4.1
            // (D190): the background wake sessions.
            SpeechContract.FEATURE_PREPARE, SpeechContract.FEATURE_RESIDENT, SpeechContract.FEATURE_BACKGROUND_WAKE,
            // Roadmap P15.3.3 (D263): the word timestamps of the version 3 features.
            SpeechContract.FEATURE_TIMESTAMPS,
            // Roadmap P15.4.3 / P15.4.4 (D275, D277 - D279): pause / resume and yielding to other apps.
            SpeechContract.FEATURE_PAUSE, SpeechContract.FEATURE_AUTO_YIELD,
        )

        /** The version 3 features this build declares (roadmap D193). zh-CN: 本构建声明的版本 3 功能 (路线图 D193). */
        val FEATURES_V3: Set<String> = SpeechContract.FEATURES_V3

        /** Action ids of the resident rules (roadmap P11.3.1). zh-CN: 常驻规则的动作 id (路线图 P11.3.1). */
        val RESIDENT_ACTIONS: Set<String> = setOf("open", "script", "broadcast", "notify")

        /**
         * Added by AndroidX to the merged Manifest on its own (core 1.9+ declares the dynamic receiver permission).
         * zh-CN: AndroidX 自行加入合并 Manifest 的权限 (core 1.9+ 声明的动态接收器权限).
         */
        val MERGED_PLATFORM_PERMISSIONS: Set<String> = setOf("$PACKAGE.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")

        const val PACKAGE = "io.github.supermonster003.autojs6.plugin.three.macaw.speech"

        /**
         * Exported library components merged in by AndroidX, with the system permission that protects them: Compose pulls in
         * profileinstaller, whose receiver only answers holders of DUMP (adb, the system).
         * zh-CN: AndroidX 合并进来的导出库组件及保护它们的系统权限: Compose 引入 profileinstaller, 其接收器只响应持有 DUMP 的调用方
         * (adb 与系统).
         */
        fun systemTtsComponents(): Set<String> = setOf(
            ThreeMacawSpeechTtsEngineService::class.java.name, CheckVoiceDataActivity::class.java.name, GetSampleTextActivity::class.java.name,
        )

        /** Roadmap P5: the screens the launcher and the system TTS settings open. zh-CN: 启动器与系统 TTS 设置打开的界面. */
        fun screenEntries(): Set<String> =
            setOf(
                "$PACKAGE.ui.home.HomeActivity", "$PACKAGE.ui.settings.SettingsActivity", "$PACKAGE.ui.settings.RecognitionSettingsAlias",
                "$PACKAGE.ui.settings.TriggerSettingsAlias", "$PACKAGE.ui.settings.ResidentSettingsAlias",
            )

        /** Roadmap P5.7: the assistant services and the recognition service with their permission. zh-CN: 助理服务与识别服务及其权限. */
        fun assistantComponents(): Map<String, String?> = mapOf(
            "$PACKAGE.assistant.MacawVoiceInteractionService" to "android.permission.BIND_VOICE_INTERACTION",
            "$PACKAGE.assistant.MacawVoiceInteractionSessionService" to "android.permission.BIND_VOICE_INTERACTION",
            "$PACKAGE.recognition.MacawRecognitionService" to null,
        )

        /**
         * Roadmap P7.1: the trigger entries the system binds or broadcasts to, with their permission.
         * zh-CN: 路线图 P7.1: 由系统绑定或广播的触发式入口及其权限.
         */
        fun triggerComponents(): Map<String, String?> = mapOf(
            "$PACKAGE.trigger.VoiceTileService" to "android.permission.BIND_QUICK_SETTINGS_TILE",
            "$PACKAGE.trigger.KeyTriggerService" to "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "$PACKAGE.trigger.VoiceWidgetProvider" to null,
        )

        val LIBRARY_COMPONENTS: Map<String, String> = mapOf("androidx.profileinstaller.ProfileInstallReceiver" to "android.permission.DUMP")

        /**
         * Debug builds only (`app/src/debug/AndroidManifest.xml`): the adb switch of the resident wake word (roadmap P7.4)
         * and its hit injection (roadmap P11.3.5), for holders of DUMP only; a release build has neither.
         * zh-CN: 仅调试构建 (`app/src/debug/AndroidManifest.xml`): 常驻唤醒的 adb 开关 (路线图 P7.4) 及其命中注入 (路线图 P11.3.5), 只对持有 DUMP
         * 的调用方开放; release 构建两者都没有.
         */
        val DEBUG_COMPONENTS: Map<String, String> = mapOf(
            "$PACKAGE.ResidentDebugActivity" to "android.permission.DUMP",
            "$PACKAGE.ResidentDebugHitReceiver" to "android.permission.DUMP",
        )

        /** The Parcelize-generated `CREATOR` is a JVM static field that Kotlin sources cannot name directly. */
        @Suppress("UNCHECKED_CAST")
        val pluginInfoCreator: Parcelable.Creator<PluginInfo> =
            PluginInfo::class.java.getField("CREATOR").get(null) as Parcelable.Creator<PluginInfo>
    }

}
