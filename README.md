<!--suppress HtmlDeprecatedAttribute, HttpUrlsUsage -->

<div align="center">
  <p>
    <picture>
      <source srcset="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/app/src/main/res/mipmap-night/ic_launcher.png?raw=true" media="(prefers-color-scheme: dark)" />
      <img src="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/app/src/main/res/mipmap/ic_launcher.png?raw=true" alt="autojs6-plugin-three-macaw-speech-ic-launcher" border="0" width="128" />
    </picture>
  </p>

  <p>离线语音识别, 唤醒词检测, 语音活动检测与神经网络语音合成, 可注册为系统 TTS 引擎</p>

  <p>
    <a href="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/releases"><img alt="GitHub release (latest by date)" src="https://img.shields.io/github/v/release/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech?label=Release"/></a>
    <a href="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/issues"><img alt="GitHub closed issues" src="https://img.shields.io/github/issues/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech?color=A24232&label=Issues"/></a>
    <a href="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/LICENSE"><img alt="GitHub License" src="https://img.shields.io/github/license/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech?color=534BAE&label=License"/></a>
  </p>
</div>

******

### 语言 (Languages)

******

当前 README.md 支持以下语言:

- 简体中文 [zh-Hans] # 当前
- [繁體中文 (香港) [zh-Hant-HK]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-zh-Hant-HK.md)
- [繁體中文 (台灣) [zh-Hant-TW]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-zh-Hant-TW.md)
- [English [en]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-en.md)
- [Français [fr]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-fr.md)
- [Español [es]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-es.md)
- [日本語 [ja]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-ja.md)
- [한국어 [ko]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-ko.md)
- [Русский [ru]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-ru.md)
- [العربية [ar]](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/.readme/README-ar.md)

******

### 简介

******

3-Macaw Speech 基于 [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 在设备上离线完成语音识别, 语音活动检测, 唤醒词检测与神经网络语音合成. 全部计算都在本机进行, 音频不会上传.

插件是独立安装的 APK, 有自己的界面, 用来下载与管理模型, 试听试说并调整设置. AutoJs6 脚本通过全局模块 `speech` 使用这些能力; 合成能力还注册为 Android 系统 TTS 引擎, 识别能力还以系统语音输入, 系统语音识别服务与数字助理的形式提供, 因此其他应用也能使用. 识别与合成模型不随 APK 提供, 按需下载, 只有语音活动检测模型随包内置.

> 在脚本中使用 `speech` 模块需要 AutoJs6 6.8.0 (内部版本号 5456) 或更高版本. 系统 TTS 引擎, 系统语音输入, 语音识别服务, 数字助理与插件自己的界面不依赖 AutoJs6, 安装插件并下载模型后即可使用.

******

### 功能亮点

******

- 语音识别: 麦克风流式听写 (实时返回部分结果与整句结果) 与音频文件识别 (WAV, MP3, AAC, Ogg, FLAC 等, 也可以是视频文件中的声音), 提供中文, 英文, 中英混合以及日语, 韩语, 粤语的离线模型. 法语, 俄语与韩语也有流式模型, 可以边说边出字. 1.3.0 新增西班牙语离线模型 (带标点), 以及可自动判断语言的八语流式模型: 阿拉伯语, 印尼语, 泰语, 越南语, 日语, 俄语, 中文与英文. 1.7.0 起, 脚本识别时可以取得每个字词的开始与结束时间, 用来制作字幕 (需要 AutoJs6 6.8.1 或更高版本).
- 自动标点: 装上标点模型后, 流式模型听写或识别出的每句话会自动加上逗号, 句号与问号 (中文与英文), 英文还会恢复大写; SenseVoice 自带标点, 不受影响. 标点模型在首页的 "标点" 分组里下载.
- 语音活动检测: 内置 silero VAD v5, 既可单独切分音频中的语音段, 也用于听写时的自动断句.
- 唤醒词: 直接填写关键词原文 (例如 `小六小六` 或 `hey macaw`), 无需训练模型, 唤醒后可自动转入听写.
- 语音合成: 多种中英文神经网络音色, 可合成到 WAV 文件, 也可以作为系统 TTS 引擎供 AutoJs6 的 `tts` 模块和其他应用使用. 另有法语, 西班牙语, 德语与俄语的 Piper 声音 (仅限非商业用途). 1.3.0 新增 Kokoro v1.0 多语言声音 (英语, 西班牙语, 法语, 印地语, 意大利语, 巴西葡萄牙语与中文), 以及阿拉伯语与韩语声音 (仅限非商业用途). 1.7.0 新增 Matcha-TTS 中英文声音 (一个清晰响亮的女声), 作为推荐的默认中文音色; 所有声音的输出统一到相同的响度.
- 系统语音输入: 其他应用 (例如 3-Stove Agent) 的麦克风按钮可以使用离线识别, 在底部弹层中说一句话, 识别出的文字直接交回该应用.
- 数字助理: 把 3-Macaw Speech 选为默认数字助理应用后, 长按电源键或 Home 键说一句话, 需要时编辑识别出的文字, 再交给 3-Stove Agent, 3-Stone AI 等接收语音指令的应用, 或复制. 它也提供系统语音识别服务: Android 11 及以下选它为助理时一般会一并设为默认识别服务; Android 12 起需在系统的语音输入设置里另行选择 (部分手机没有这项设置), 应用也可以直接指定它.
- 触发式入口: 不必长按电源键也能打开同一个听写弹层: 快速设置磁贴 (锁屏上也能用), 桌面小部件与应用图标快捷方式, 可拖动的悬浮麦克风 (默认关闭), 长按或双击音量键的按键触发 (只过滤按键的无障碍服务, 默认关闭), 以及蓝牙耳机的语音键. 平时不录音, 只在弹层听写的几秒内使用麦克风.
- 常驻唤醒 (默认关闭): 开启后说出唤醒词 (默认 `小鹦小鹦` 与 `Hey Macaw`, 可修改) 即打开同一个听写弹层, 熄屏或锁屏时也会点亮屏幕, 并朗读识别出的文字. 监听期间麦克风指示灯常亮, 有一条常驻通知, 也更耗电 (默认开启的省电模式在安静时不运行唤醒词模型, 插件占用的 CPU 少得多); 可设监听时长 (10, 30, 60 分钟后自动关闭或一直开着) 与只在充电时监听. 脚本, 其他应用或其他入口要用麦克风时自动让出, 用完后继续. 1.6.0 起唤醒词至多 10 个, 每个词可以单独选择命中后的动作: 打开听写弹层, 运行 AutoJs6 脚本 (后台和锁屏时也能运行), 向 AutoJs6 发系统广播 (触发它由广播启动的定时任务), 或只发通知; AutoJs6 6.8.1 起脚本也可以用 `speech.resident` 读写唤醒词, 开关常驻唤醒并监听命中. 1.7.0 起, 别的应用自己开始录音时 (例如输入法的语音输入, 录音机), 常驻唤醒同样会让出麦克风, 对方停止约 2 秒后继续 (可在设置中关闭 "别的应用录音时让出麦克风"; Android 9 及以下只在监听开始或恢复时让出); AutoJs6 6.8.1 起脚本也可以暂停与恢复监听.
- 说话人识别 (1.3.0): 在设置 > 常驻唤醒 > 说话人中输入名字并跟读 3 句话, 即可注册自己的声音 (可以注册多人, 也可以用试验证查看分数). 打开 "只听主人" 后, 常驻唤醒听到唤醒词时先比对声音, 只有与已注册的人相符才打开弹层, 别人说唤醒词会被忽略; 磁贴, 小部件, 耳机键等手动入口不受影响. 脚本可以用 `speech.speaker` 注册, 验证与辨认说话人 (需要 AutoJs6 6.8.0 及以上). 说话人识别模型约 26.5 MB, 在 "说话人" 页按提示下载.
- 音频分析 (1.3.0): 试听试说页的文件识别还可以分离说话人 (标出谁在什么时候说话, 能用已注册的声音认出名字; 选 "分离 + 转写" 还会把每个人说的话转成文字), 识别语种 (Whisper 的 99 种语言), 以及给声音打标签 (人声, 音乐, 动物, 车辆, 警报等 AudioSet 的 527 类). 下载模型后全部在手机上离线完成 (页面会提示需要哪些模型). 脚本可以用 `speech.diarize`, `speech.detectLanguage` 与 `speech.tag` 调用 (需要 AutoJs6 6.8.0 及以上).
- 音频试听 (1.4.0): 试听试说页的文件识别可以播放所选文件, 能拖动进度, 0.5 倍到 2 倍变速, 前后跳 5 秒. 正在播放的句子会高亮, 点一句就从那里播放, 还可以切换成大字的歌词式视图. 插件只保留最近一个文件的读取权限, 清除结果或换文件时放弃.
- 模型更新提示 (1.4.0): 已安装的模型有新版本时, 首页的模型卡片标出 "可更新 (v2)", 点一下就能更新. 新版下载并校验通过后才替换旧版, 更新失败或中途暂停都不影响使用, 进行中的任务用旧版做完.
- 引擎预热与保留 (1.6.0): 插件按设置在模型空闲一段时间后释放它, 下次识别要重新加载 (较新的手机约 0.6 到 1.4 秒, 低端手机可达 4 秒). AutoJs6 6.8.1 起, 在脚本开头调用 `speech.prepare()` 即可提前加载, 之后第一次听写立即开始; `listen` 与 `wake` 的 `keepLoaded` 选项让模型在会话结束后继续保留. 设置中的 "空闲模型释放" 也可以选 "不释放".
- 插件工具 (需要 AutoJs6 6.8.0 及以上): 提供 `speech_listen` (听一句话并返回识别出的文字), `speech_speak` (朗读一段文字), `speech_transcribe` (识别手机上的音频文件) 与 `speech_synthesize` (把文字合成为 WAV 或 M4A 文件) 四个工具. MCP Server 插件用它们让电脑上的 AI 助手通过手机听和说, 脚本也可以用 `plugins.tools` 调用. 1.3.0 新增 `speech_speaker_verify` (判断一段录音是不是某位已注册的人) 与 `speech_speaker_identify` (在已注册的人中找出最像的一位), 结果只有名字与分数. 1.3.0 另新增三个分析工具: `speech_diarize` (分离说话人, 文件最长 10 分钟), `speech_detect_language` (识别语种) 与 `speech_tag` (给声音打标签).
- 模型管理: 从签名的模型目录下载, 逐个文件校验 SHA-256 后才启用, 也可以导入本地模型; 仅限非商业用途的模型在下载前会提示许可.
- 独立界面: 首页显示运行状态并管理模型, 试听试说页直接试验听写, 唤醒词与合成, 还能把手机上的音频或视频文件识别成文字, 保存为文本或 SRT 字幕, 设置页调整语言, 夜间模式, 主题色, 启动器图标与识别合成的默认值, 外观默认跟随 AutoJs6.

******

### 界面截图

******

以下截图来自 Sony XQ-DQ72 (Android 13). 听写内容是 sherpa-onnx 测试录音经手机扬声器播放后识别的结果, 不含个人数据.

<table>
  <tr>
    <td align="center">
      <img src="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/docs/images/screenshots/home.png?raw=true" alt="首页: 运行状态与按用途分组的模型" width="360" />
      <br />
      <sub>首页: 运行状态与按用途分组的模型</sub>
    </td>
    <td align="center">
      <img src="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/docs/images/screenshots/tryout-dictation.png?raw=true" alt="试听试说: 实时听写" width="360" />
      <br />
      <sub>试听试说: 实时听写</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/docs/images/screenshots/voice-input.png?raw=true" alt="系统语音输入: 其他应用打开的底部弹层" width="360" />
      <br />
      <sub>系统语音输入: 其他应用打开的底部弹层</sub>
    </td>
    <td align="center">
      <img src="https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/docs/images/screenshots/assistant.png?raw=true" alt="数字助理: 编辑识别结果并选择交给哪个应用" width="360" />
      <br />
      <sub>数字助理: 编辑识别结果并选择交给哪个应用</sub>
    </td>
  </tr>
</table>

******

### 安装与使用

******

1. 从 [Releases](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/releases) 下载与设备 ABI 对应的 APK 并安装: 大多数手机选择 `arm64-v8a`, 不确定时选择适用于全部设备但体积更大的 `universal`.
2. 打开 3-Macaw Speech, 在首页授予麦克风权限, 并在识别, 唤醒词与合成各组中下载需要的模型 (目录推荐的模型是较好的起点, 见下文模型表). Android 13 及以上首次下载时还会请求显示下载进度通知.
3. 在 AutoJs6 中使用: 将 AutoJs6 升级到 6.8.0 (内部版本号 5456) 或更高版本, 在插件中心启用 3-Macaw Speech, 然后在脚本中调用 `speech` 模块 (见下文脚本 API). AutoJs6 的示例代码 > 3-Macaw Speech 中有四个可直接运行的示例.
4. 在其他应用中使用: 系统 TTS 引擎见下文系统 TTS 设置; 系统语音输入, 语音识别服务与数字助理见常见问题.

> 每种 ABI 各有一个安装包, 另有适用于全部设备的 `universal` 安装包. 安装包不含识别与合成模型, 模型在插件界面或脚本中按需下载, 也可以从本地文件导入.

******

### 模型

******

识别, 标点, 唤醒词, 合成, 说话人与音频分析模型的体积在 6 MB 到 410 MB 之间, 因此不随 APK 提供. 插件内置一份签名的模型目录, 从 AutoJs6 共享资源仓库的不可变发布下载模型, 镜像不可用时回退到 sherpa-onnx 的上游地址; 两条路径都要逐个文件校验 SHA-256 后才启用模型. 1.7.0 的目录包含以下模型 (大小为安装后占用的空间):

| 模型 ID | 用途 | 语言 | 大小 | 许可 | 商业用途 |
| --- | --- | --- | --- | --- | --- |
| `asr.sense-voice.zh-en-ja-ko-yue.2024-07-17.int8` (推荐) | 识别 (离线, 带标点) | zh, en, ja, ko, yue | 239.5 MB | FunASR Model License 1.1 | 可以 |
| `asr.zipformer-streaming.zh-en.2023-02-20.int8` (推荐) | 识别 (流式) | zh, en | 199.1 MB | Apache-2.0 | 可以 |
| `asr.zipformer-streaming.en.2023-06-26.int8` (推荐) | 识别 (流式) | en | 70.3 MB | Apache-2.0 | 可以 |
| `asr.zipformer-streaming.zh.2025-06-30.int8` | 识别 (流式) | zh | 167.4 MB | 未声明 | 仅限非商业用途 |
| `asr.zipformer-streaming.fr.2023-04-14.int8` (推荐) | 识别 (流式) | fr | 129.0 MB | Apache-2.0 | 可以 |
| `asr.zipformer-streaming.ru.2025-08-16.int8` (推荐) | 识别 (流式) | ru | 28.6 MB | Apache-2.0 | 可以 |
| `asr.zipformer-streaming.ko.2024-06-16.int8` | 识别 (流式) | ko | 140.9 MB | Apache-2.0 | 仅限非商业用途 |
| `asr.nemo-transducer.es.2026-05-03.int8` (推荐) | 识别 (离线, 带标点) | es | 136.5 MB | CC-BY-4.0 | 可以 |
| `asr.zipformer-streaming.ar-en-id-ja-ru-th-vi-zh.2025-02-10.int8` | 识别 (流式) | ar, en, id, ja, ru, th, vi, zh | 338.9 MB | Apache-2.0 | 未知 |
| `punct.ct-transformer.zh-en.2024-04-12.int8` (推荐) | 标点 | zh, en | 75.5 MB | Apache-2.0 | 可以 |
| `punct.cnn-bilstm.en.2024-08-06.int8` (推荐) | 标点 | en | 7.6 MB | Apache-2.0 | 可以 |
| `kws.zipformer.zh-en.2025-12-20` (推荐) | 唤醒词 | zh, en | 8.8 MB | Apache-2.0 | 可以 |
| `tts.matcha.icefall.zh-en` (推荐) | 合成 (说话人: 1, 16 kHz) | zh, en | 149.2 MB | Apache-2.0, GPL-3.0-or-later (espeak-ng-data) | 未知 |
| `tts.vits.melo.zh-en` | 合成 (说话人: 1, 44.1 kHz) | zh, en | 177.4 MB | MIT | 可以 |
| `tts.vits.icefall.zh-aishell3` | 合成 (说话人: 174, 8 kHz) | zh | 32.8 MB | 未声明 | 未知 |
| `tts.kokoro.multi-lang.v1_1` | 合成 (说话人: 103, 24 kHz) | zh, en | 405.6 MB | Apache-2.0, GPL-3.0-or-later (espeak-ng-data) | 可以 |
| `tts.matcha.icefall.zh-baker` | 合成 (说话人: 1, 22.05 kHz) | zh | 81.0 MB | 未声明, MIT (声码器) | 仅限非商业用途 |
| `tts.vits.piper.en-us-lessac-medium` | 合成 (说话人: 1, 22.05 kHz) | en | 81.1 MB | MIT, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.vits.piper.fr-fr-siwis-medium.int8` | 合成 (说话人: 1, 22.05 kHz) | fr | 36.6 MB | MIT, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.vits.piper.es-es-davefx-medium.int8` | 合成 (说话人: 1, 22.05 kHz) | es | 36.6 MB | MIT, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.vits.piper.de-de-thorsten-medium.int8` | 合成 (说话人: 1, 22.05 kHz) | de | 36.6 MB | MIT, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.vits.piper.ru-ru-denis-medium.int8` | 合成 (说话人: 1, 22.05 kHz) | ru | 36.6 MB | MIT, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.kokoro.multi-lang.v1_0.int8` | 合成 (说话人: 49, 24 kHz) | en, es, fr, hi, it, pt, zh | 168.9 MB | Apache-2.0, GPL-3.0-or-later (espeak-ng-data) | 可以 |
| `tts.vits.piper.ar-jo-sa-dii-high.int8` | 合成 (说话人: 1, 22.05 kHz) | ar | 36.6 MB | CC-BY-NC-SA-4.0, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.vits.piper.ar-jo-sa-miro-v2-high.int8` | 合成 (说话人: 1, 22.05 kHz) | ar | 36.6 MB | CC-BY-NC-ND-4.0, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `tts.vits.mimic3.ko-ko-kss-low` | 合成 (说话人: 1, 22.05 kHz) | ko | 80.8 MB | CC0-1.0, GPL-3.0-or-later (espeak-ng-data) | 仅限非商业用途 |
| `speaker.eres2net.3dspeaker.en-voxceleb` (推荐) | 说话人识别 | en, zh | 26.5 MB | Apache-2.0 | 可以 |
| `segment.pyannote.3-0` (推荐) | 说话人分割 | 不限 | 6.0 MB | MIT | 仅限非商业用途 |
| `langid.whisper.tiny.int8` (推荐) | 语种识别 | 99 种语言 | 102.8 MB | MIT | 未知 |
| `langid.whisper.base.int8` | 语种识别 | 99 种语言 | 159.8 MB | MIT | 未知 |
| `tagger.ced.mini.int8` (推荐) | 音频标签 | 不限 | 10.5 MB | CC-BY-4.0, CC-BY-SA-4.0 (AudioSet labels) | 可以 |

仅限非商业用途或许可未知的模型在下载前会提示许可, 脚本下载时需要显式传入 `acceptLicense: true`. 中文流式 2025 模型的权重未声明许可, 训练数据含仅限非商业用途的语料, 因此只从 sherpa-onnx 的上游地址下载, 不经共享资源仓库镜像. Kokoro 与各个 Piper 合成模型附带 eSpeak NG 的发音数据 (espeak-ng-data, GPL-3.0-or-later). 韩语流式模型的训练数据 (KsponSpeech) 只向韩国国民开放申请, 在韩国境外使用需要另签协议, 因此按仅限非商业用途标注, 也不经共享资源仓库镜像, 只从上游地址下载 (下载约 418 MB, 安装后 141 MB). 法语, 西班牙语, 德语与俄语四个 Piper 声音都由英文 lessac 声音微调而来, 与它一样仅限非商业用途. 八语流式模型 (PengChengStarling) 的权重为 Apache-2.0, 但发布者没有列出训练数据, 因此商业用途标为未知. 阿拉伯语 dii 与 miro 声音都由 CC BY-NC-ND 4.0 的合成语音训练, dii 本身为 CC BY-NC-SA 4.0, miro 为 CC BY-NC-ND 4.0; miro 不允许改编, 因此只从上游地址下载, 不经共享资源仓库镜像. 韩语 KSS 声音的权重为 CC0, 但训练数据 (KSS) 为 CC BY-NC-SA 4.0, 因此按仅限非商业用途标注. 说话人分割模型 (pyannote segmentation 3.0) 的权重为 MIT, 但训练数据中的 MSDWild 仅限研究用途, 因此按仅限非商业用途标注. 两个 Whisper 语种识别模型的权重为 MIT, 但 OpenAI 没有公开训练数据, 因此商业用途标为未知. CED-mini 音频标签模型的权重为 CC BY 4.0, 随附的 AudioSet 类别表为 CC BY-SA 4.0. 默认中文音色 `tts.matcha.icefall.zh-en` 的权重为 Apache-2.0, 但发布者没有公开训练数据, 因此商业用途标为未知; 它同样附带 eSpeak NG 的发音数据.

首页的导入本地模型可以从 tar, tar.bz2 或 zip 归档或文件夹导入模型: 与目录模型一致的文件按该模型登记, 其他文件在填写种类, 模型类型, 名称与语言后作为自定义模型导入. 导入通过系统文件选择器完成, 不需要存储权限.

******

### 系统 TTS 设置

******

1. 在插件首页的合成组中下载至少一个合成模型. 推荐 `tts.matcha.icefall.zh-en` (中英文, 一个清晰响亮的女声, 安装后约 149 MB): 未在设置中指定默认模型时, 下载后它就是默认中文音色. 空间紧张时可用体积最小的 `tts.vits.icefall.zh-aishell3` (中文, 174 个说话人, 8 kHz, 清晰度较差).
2. 打开系统的文字转语音设置, 把首选引擎设为 3-Macaw Speech. 插件首页状态卡中的系统文字转语音引擎一行可以直接打开该页面; 手动查找时, 它通常位于 设置 > 无障碍 > 文字转语音输出, 或 设置 > 系统 > 语言和输入法 > 文字转语音输出 (各厂商的名称略有不同).
3. 点按引擎旁的设置按钮会打开 3-Macaw Speech 的设置页, 在合成组中为各语言选择默认语音并选择说话人. 语速由系统设置或请求朗读的应用决定, 设置页的 "系统朗读语速" 一行显示当前的系统语速 (不是 1.0 倍时会提醒), 点按可打开系统设置修改; 音调不受支持.
4. 回到系统设置点按试听, 即可用该语言的默认语音朗读示例文本.

每个模型的每个说话人都是一个语音, 名为 `<模型 ID>/<说话人编号>`, 双语模型的说话人另有 `<模型 ID>/<说话人编号>/en-US` 用于英文. AutoJs6 脚本不修改系统设置也能使用该引擎: `tts(text, { engine: "io.github.supermonster003.autojs6.plugin.three.macaw.speech" })`, 或用 `speech.speak(text, { model, speaker })` 直接指定模型与说话人.

******

### 脚本 API

******

AutoJs6 6.8.0 (内部版本号 5456) 起, 脚本通过全局模块 `speech` (也可写作 `$speech`) 使用这些能力. 下面四段示例可以分别运行: 听写 30 秒并把每句话追加到文件, 用唤醒词唤醒后听一句话, 合成到文件并朗读, 以及 (AutoJs6 6.8.1 起) 预先加载引擎后听一句话, 并给常驻唤醒设置一个运行脚本的唤醒词:

```javascript
// 1. Dictation: partial text while you speak, one final per sentence, 30 seconds in all
let session = speech.listen({ silenceEndMillis: 1500, timeoutMillis: 0 });
session.on("partial", (e) => console.log("...", e.text));
session.on("final", (e) => files.append("./dictation.txt", e.text + "\n"));
setTimeout(() => session.stop(), 30000);

// 2. A wake word, then one round of dictation on the same recording
let wake = speech.wake(["hey macaw", "小六小六"], { thenListen: true });
wake.on("wake", (e) => e.listen.on("final", (r) => {
    console.log(e.keyword, r.text);
    wake.stop();
}));

// 3. Synthesis to a WAV file, and speech through the system TTS engine
let result = speech.synthesize("Task completed", "./done.wav", { model: "tts.vits.melo.zh-en" });
console.log(result.durationMillis, result.sampleRate);
speech.speak("任务完成");
tts("Task completed", { engine: "io.github.supermonster003.autojs6.plugin.three.macaw.speech" });

// 4. AutoJs6 6.8.1 and later: load the engine first, so the dictation starts at once,
//    keep it 30 minutes after the session, and let a resident wake word run a script
speech.prepare();
let quick = speech.listen({ keepLoaded: 30 });
quick.on("final", (e) => {
    console.log(e.text);
    quick.stop();
});
speech.resident.set(["小六小六", { keyword: "打开备忘", action: "script", script: "./memo.js" }]);
speech.resident.enable();
```

- `speech.listen(options)` 打开听写会话, 通过 `ready`, `partial`, `final`, `endpoint`, `vad`, `warning`, `error` 与 `end` 事件返回结果, `stop()` 提前结束; `speech.recognize(path)` 识别音频文件 (WAV 以外的格式需要 AutoJs6 6.8.0 及以上; 也接受 16 kHz PCM), `speech.detectVoice(path)` 列出其中的语音段.
- `speech.listen` 与 `speech.recognize` 的 `punctuation` 选项默认为 true: 模型自带标点 (SenseVoice) 时保留, 流式模型的结果由已安装的标点模型补上标点 (中文与英文, 英文同时恢复大小写), 没有覆盖该语言的标点模型时保持原样; 设为 false 去掉所有标点. 标点模型只在插件首页管理, 不出现在 `speech.models` 中.
- AutoJs6 6.8.1 起: `speech.recognize`, `recognizeAsync` 与 `speech.listen` 加上 `timestamps: true` 选项 (`speech.wake` 写在 `thenListen` 中) 后, 识别结果的每一段与每个 `final` 事件都带上 `words` (每个字词的 `text`, `startMillis` 与 `endMillis`), 可用来制作字幕. 开始时间来自模型, 结束时间是推算的 (约有 0.3 秒偏差); 插件模型目录中的识别模型都提供时间, 不提供时间的模型照常识别并给出警告 (需要插件 1.7.0 或更高版本).
- `speech.wake(keywords, options)` 打开唤醒词会话, 关键词直接写原文 (至多 50 个); `thenListen` 让每次唤醒后在同一录音上转入一轮听写, 该轮的会话由 `wake` 事件的 `listen` 属性给出. 插件 1.7.0 起 (需要 AutoJs6 6.8.1 或更高版本), 唤醒会话可以用 `pause()` / `resume()` 暂停与恢复, 暂停时停止录音, 把麦克风交给别的应用; `autoYield` 选项让它在别的应用录音时自动让出, 对方停止约 2 秒后恢复 (以 `background: true` 打开的会话不传此选项时跟随设置中的 "别的应用录音时让出麦克风").
- AutoJs6 6.8.1 起: `speech.prepare(options)` 在第一个会话之前加载识别或唤醒词模型的引擎 (`kind: 'asr'` 或 `'kws'`, 省略 `model` 时用默认模型), 返回租约 (`leaseId`, `modelId`, `loadMillis`), `prepareAsync` 返回 Promise; `speech.release(leaseId?)` 归还租约, 脚本退出时自动归还. `listen` 与 `wake` 的 `keepLoaded` 选项 (`true`, 或 1 到 1440 分钟) 让会话用过的引擎在结束后继续保留. 同一 AutoJs6 的全部脚本合计至多 16 个租约.
- AutoJs6 6.8.1 起: `speech.resident` 管理常驻唤醒: `get()` 与 `set(rules)` 读写唤醒词与动作 (至多 10 条; 字符串表示打开弹层, 对象可指定 `action` 为 `'open'`, `'script'` (配 `script` 与 `arguments`), `'broadcast'` 或 `'notify'`), `enable()` / `disable()` 开关 (系统不允许从后台开启时返回 `{ started: false, restartNeeded: true }`, 下次打开插件时生效), 只读属性 `enabled`, `on('hit', fn)` 监听每一次命中. 插件 1.7.0 起, `pause()` / `resume()` 与只读属性 `paused` 暂停与恢复常驻唤醒的监听 (不改设置中的开关, 发起暂停的脚本结束时自动恢复; 只能在 Rhino 脚本中使用), `set({ autoYield })` 与 `get()` 读写设置中的 "别的应用录音时让出麦克风".
- `speech.synthesize(text, path, options)` 合成到 WAV 文件 (至多 8000 个字符, 可选模型, 说话人与语速); `speech.speak(text, options)` 与 `tts(text, { engine })` 经系统 TTS 引擎朗读. 两者都可以用 `usage` 选择音频用途, 例如 `{ usage: 'alarm' }` 按闹钟音量朗读, 媒体音量为 0 时也能听到 (需要 AutoJs6 6.8.0 及以上).
- `speech.models` 列出, 下载 (`install`, 可报告进度), 导入, 删除模型与设置默认模型; `speech.capabilities()` 返回插件版本, 支持的功能与麦克风权限状态.
- `speech.speaker.enroll(name, files, { replace })` 注册说话人 (多段录音取平均; 同名默认追加到原有声纹, `replace: true` 重新注册), `verify(name, file)` 返回分数与是否相符, `identify(file, { topK })` 在已注册的人中找出最像的一位并列出候选, `list()` 与 `remove(name)` 管理已注册的人; `enroll`, `verify` 与 `identify` 各有返回 Promise 的 `...Async` 版本. 结果只有名字, 分数, 是否相符与阈值 (默认 0.50, 可用 `threshold` 调整), 不含声纹向量. 需要 AutoJs6 6.8.0 正式版与说话人识别模型.
- `speech.diarize(file, options)` 分离说话人, 返回按时间排列的轮次 (`segments`, 每项有 `startMillis`, `endMillis` 与从 0 编号的 `speaker`) 与人数 (`speakers`); 选项 `speakers` 指定人数 (0 为自动判断, 至多 20), `identify: true` 用已注册的声纹给说话人认出名字 (`names`). `speech.detectLanguage(file, { windows })` 逐句判断语音前几个窗口 (每个 30 秒, 默认 3 个) 的语种: `language` 是说话时长最长的语种, `candidates` 是各语种的时长占比, `segments` 是每句的语种. `speech.tag(file, { topK, timeline })` 按 10 秒的窗口打分, 返回得分最高的标签 (AudioSet 的 527 个英文标签, 默认 5 个), `timeline: true` 附上每个窗口的标签. 三者都可以用 `onProgress(done, total)` 报告进度, 各有返回 Promise 的 `...Async` 版本; 需要 AutoJs6 6.8.0 正式版与对应的模型.
- 整个插件同一时间只有一个前台麦克风会话 (听写或唤醒), 第二个以 `SESSION_BUSY` 失败; AutoJs6 6.8.1 起, `speech.wake(keywords, { background: true })` 打开的唤醒会话与常驻唤醒一起在后台检测, 其他麦克风会话到来时自动暂停让出 (`paused` 事件), 结束后恢复 (`resumed` 事件), 不会让对方失败; 缺少麦克风权限时调用以 `PERMISSION_DENIED` 失败, 打开插件首页授予即可. 别的应用正在录音, 插件打不开麦克风或收到静音时, 错误代码为 `MICROPHONE_BUSY` (AutoJs6 6.8.1 与插件 1.7.0 起): 打不开麦克风时会话失败, 收到静音时以 `warning` 事件报告, 会话继续; 开着自动让出的唤醒会话则直接让出, 不报错. 识别出的文字不会写入 AutoJs6 的日志.
- AutoJs6 6.8.0 及以上, 脚本也可以经 `plugins.tools.call` 调用这些插件工具, 例如 `plugins.tools.call('speech_speak', { text: '你好' })`; 参数与 MCP Server 看到的相同. 日常脚本直接用 `speech` 模块更灵活.
- 完整的方法, 选项, 事件与错误码见 [AutoJs6 文档](https://supermonster003.github.io/AutoJs6-Documentation/#/speech); AutoJs6 的示例代码 > 3-Macaw Speech 中有听写到文件, 唤醒词与听写, TTS 播报, 语音命令交给 Agent, 说话人识别, 说话人分离, 语种识别与音频标签八个示例.

******

### 兼容性

******

- Android 7.0 (API 24) 及以上, 目标 API 37. arm64-v8a, armeabi-v7a, x86_64 与 x86 各有安装包, 另有 universal 安装包; 原生库按 16 KB 内存页对齐, 已在 16 KB 页模拟器上验证.
- AutoJs6: 脚本中的 `speech` 模块需要 6.8.0 (内部版本号 5456) 或更高版本; 插件界面, 系统 TTS 引擎, 系统语音输入, 语音识别服务与数字助理不依赖 AutoJs6. 识别非 WAV 音频文件 (MP3, M4A 等) 与插件工具需要 AutoJs6 6.8.0 正式版或更高版本, 更早的 AutoJs6 中脚本只能识别 WAV. 脚本的 `speech.speaker`, `speech.diarize`, `speech.detectLanguage` 与 `speech.tag` 同样需要 AutoJs6 6.8.0 正式版或更高版本; 插件内的 "说话人" 页, "只听主人" 与试听试说页的文件分析不依赖 AutoJs6. 脚本的 `speech.prepare`, `prepareAsync`, `release`, `keepLoaded` 选项, `speech.wake` 的 `background` 选项与 `speech.resident` 需要 AutoJs6 6.8.1 或更高版本 (尚未发布); 设置中的唤醒词动作与 "不释放" 不依赖 AutoJs6 ("运行脚本" 动作在更早的 AutoJs6 上像听写弹层一样打开脚本, 不允许时发通知). 插件 1.7.0 新增的 `timestamps` 选项, 唤醒会话的 `pause()` / `resume()` 与 `autoYield` 选项, `speech.resident` 的 `pause()` / `resume()` / `paused` / `autoYield`, 以及错误代码 `MICROPHONE_BUSY` 同样需要 AutoJs6 6.8.1 或更高版本; 设置中的 "别的应用录音时让出麦克风" 与 "系统朗读语速" 一行不依赖 AutoJs6.
- 后台收音: 在 AutoJs6 处于前台时开始的听写或唤醒会话, AutoJs6 退到后台或熄屏后仍会继续收音 (插件以麦克风前台服务与通知保持录音). AutoJs6 已在后台时才打开的会话可能被系统静音, 此时会话收到错误码为 `PERMISSION_DENIED` 的 `warning` 事件但不会结束, AutoJs6 回到前台后恢复; 需要后台收音的脚本请在 AutoJs6 可见时开启会话.
- 实测设备: Sony G8441 (Android 9), Sony XQ-AT72 (Android 12), Sony XQ-DQ72 (Android 13), Redmi 22120RN86C (Android 13), Xiaomi Pad 23046RP50C (Android 15), OnePlus OPD2413 (ColorOS, Android 15), 以及 API 24, 35 与 37 (16 KB 页) 模拟器.
- 性能: 在低端的 Sony G8441 上, 流式模型加载约 1.7 秒, SenseVoice 约 2.8 秒, 听写处理速度约为实时的 3 倍; MeloTTS 与 Kokoro 在这类设备上合成慢于实时, AISHELL-3 最快; 默认中文音色 `tts.matcha.icefall.zh-en` 加载约 3.8 秒, 合成用时约为音频时长的五分之一. Sony XQ-DQ72 等较新设备加载约 0.5 到 1.2 秒, 合成快于实时.
- 内存: 一个识别模型加载后约占 210 到 300 MB 原生内存. 插件按设备内存的四分之一 (384 MB 到 1.5 GB) 管理已加载的模型, 空闲 5 分钟后释放 (可在设置中调整为 1 到 30 分钟, 或选 "不释放").
- 数字助理: 需要系统允许选择第三方数字助理应用. 唤起方式依系统而定: 长按 Home 键 (三键导航), 从屏幕底部角落斜向上滑, 或在系统设置中把长按电源键设为唤起数字助理. 实测的 ColorOS 与 HyperOS 平板 (Android 15) 把电源键与手势留给自家助理, 可以改用触发式入口.
- 触发式入口: 实测 Sony G8441 (Android 9), XQ-AT72 (Android 12), XQ-DQ72 (Android 13), OnePlus OPD2413 (ColorOS, Android 15), Xiaomi Pad 23046RP50C (HyperOS, Android 15), 以及 API 33 与 35 模拟器. ColorOS 与 HyperOS 在锁屏上点磁贴会先要求解锁, 解锁后打开弹层; 部分桌面接受添加小部件的请求却不显示确认, 此时按设置中的步骤手动添加. 熄屏时手机不把按键交给无障碍服务, 按键触发只在亮屏时可用. 蓝牙耳机语音键: Sony WF-1000XM4 配合 XQ-DQ72 (Android 13) 实测每次长按都打开弹层, 并用耳机麦克风收音; 其他应用 (例如 Google 应用) 也应答时系统先显示选择器. 实测 HyperOS 平板 (Xiaomi Pad 23046RP50C, Android 15) 的选择器在选中 3-Macaw Speech 后没有反应.
- 常驻唤醒: 实测 Sony G8441 (Android 9), XQ-AT72 (Android 12), XQ-DQ72 (Android 13), OnePlus OPD2413 (ColorOS, Android 15), 以及 API 35 (16 KB 页) 模拟器. 熄屏 30 分钟耗电 (Sony XQ-DQ72, Android 13; Android 按机型功耗表估算, 手机经 USB 连接, 未充电状态为模拟): 开启且省电模式开 (默认) 时 17.1 mAh, 插件 CPU 时间 235 秒; 关掉省电模式时 17.9 mAh, 454 秒 (平均约占一个 CPU 核心的四分之一); 两种情况都一直在录音, 估算中约 14 mAh 算在录音本身上. 那次测试时周围一直有声音, 省电模式减少的主要是 CPU; 在安静的房间里 (Sony G8441, Android 9, 熄屏 10 分钟) 插件 CPU 时间从 265 秒降到 26 秒. 关闭常驻唤醒时 0.006 mAh, 插件没有在运行. 实际耗电因机型与周围的声音而异. 1.6.0 把唤醒词上限提高到 10 个后, 同一台 Sony XQ-DQ72 熄屏 30 分钟 (省电模式开), 10 个唤醒词为 14.2 mAh, 5 个为 15.9 mAh, 都不高于上面的结果.
- 插件工具: 实测 Sony G8441 (Android 9), XQ-DQ72 (Android 13), OnePlus OPD2413 (ColorOS, Android 15), 以及 API 24 与 35 模拟器 (API 24 只测不需要模型的部分); 经 MCP Server 调用实测 Sony G8441 (Android 9).
- 标点与 1.2.0 新增模型: 实测 Sony XQ-AT72 (Android 12). 开启标点时, 中文, 英文与中英混合录音都加上了标点, 字词与关闭时相同; 俄语与法语 Piper 声音合成的句子由同语言的流式模型识别回来, 字错率分别为 7.9% 与 0%; 西班牙语与德语声音合成正常, 韩语模型只验证了能加载 (没有韩语测试录音).
- 1.3.0 新增模型: 实测 Sony G8441 (Android 9), XQ-DQ72 (Android 13) 与 API 35 模拟器 (安装, 使用与删除). 测试录音里没有西班牙语, 阿拉伯语与韩语, 因此用合成的句子由识别模型读回: Kokoro v1.0 的西班牙语声音由 NeMo 读回, 字错率 0% 到 6.5%; 两个阿拉伯语声音由八语模型读回, 均为 3.0% (模拟器上 miro 为 33%); 韩语声音由 SenseVoice 读回, 0%; 八语模型识别英文录音的字错率为 0% 到 1.1%. 八语模型加载后峰值内存约 600 MiB (G8441) 到 880 MiB (XQ-DQ72); Kokoro v1.0 在 G8441 上合成慢于实时 (约为音频时长的 4 到 6 倍), 在 XQ-DQ72 上接近实时.
- 试听试说页识别文件: 实测 Sony G8441 (Android 9), XQ-AT72 (Android 12), OnePlus OPD2413 (ColorOS, Android 15), 以及 API 24 与 35 模拟器. 在 OnePlus OPD2413 上, 一段 10 分 03 秒的 MP3 约 21 秒识别完 (SenseVoice, 开启自动标点); 离开页面后识别照常进行, 通知里显示进度.
- 说话人识别: 实测 Sony XQ-AT72 (Android 12), XQ-DQ72 (Android 13), 以及 API 24 与 35 (16 KB 页) 模拟器 (注册, 验证, 辨认, 列出与删除, 以及 "只听主人" 的放行与拒绝; 使用 LibriSpeech 的两位朗读者与合成的唤醒词). 同一人的 2 秒片段得分 0.75 到 0.79, 另一人低于 0.08, 默认阈值 0.50; 在电脑上用 40 位英语与 12 位中文说话人测得, 2 秒片段误拒约 2.5% (英语) 与 0% (中文), 误收约 0.05% 与 0.9%. "只听主人" 的比对在 Sony 手机上约 0.15 到 0.25 秒.
- 音频分析: 实测 Sony G8441 (Android 9), OnePlus OPD2413 (ColorOS, Android 15), 以及 API 24 与 35 (16 KB 页) 模拟器 (分离与认人, 语种, 标签, 取消, 文件页, 三个工具与 AutoJs6 脚本). 两位 LibriSpeech 朗读者轮流朗读的 42.5 秒录音在各机上都分出 2 人 7 段, 按时长算 93% 的语音归到了正确的人; 已注册的一位被认出 (分数 0.85), 另一位没有 (0.01). 中文, 俄语与英文录音的语种都判断正确, 音乐, 白噪声与提示音都标在了对应的 10 秒窗口. 10 分钟录音在 OnePlus OPD2413 上分离约 70 秒, 识别语种 2.5 秒, 打标签 3.8 秒; 在 Sony G8441 上分别为 222 秒 (峰值内存约 470 MiB), 12 秒与 15 秒.
- 引擎预热与后台唤醒 (1.6.0): 实测 Sony G8441 (Android 9), OnePlus OPD2413 (ColorOS, Android 15) 与 API 35 (16 KB 页) 模拟器, 配合 AutoJs6 6.8.1 开发版. 插件被系统关闭后, 脚本先 `speech.prepare()` 再听写, 首次听写从调用到就绪由 1.4 秒降到 0.08 秒 (OnePlus), 由 4.2 秒降到 0.25 秒 (G8441); 用 `keepLoaded` 或 "不释放" 时, 闲置 10 到 30 分钟后再听写仍不用重新加载 ("不释放" 时插件常驻约 300 到 540 MB 内存). 后台唤醒会话与常驻唤醒同时开着时, 脚本听写正常开始, 结束后两者按开启顺序恢复, 唤醒词命中率与前台唤醒相同.
- 字词时间戳与别的应用录音 (1.7.0): 字词时间戳实测 Sony G8441 (Android 9) 与 XQ-AT72 (Android 12): 流式中英模型与 SenseVoice 识别中文, 英文与中英混合录音时, 每个字词的时间都落在所在语音段之内, 识别出的文字与不取时间时相同. 让出麦克风实测 XQ-AT72 (Android 12, Gboard) 与 Xiaomi Pad 23046RP50C (HyperOS, Android 15, 搜狗输入法): 常驻唤醒与后台脚本唤醒开着时, 测试录音应用与输入法的语音输入各录音 5 次, 每次都录到声音, 对方停止后约 2 秒恢复监听, 恢复后唤醒词每次命中; Xiaomi Pad 上开着自动让出时插件空闲 30 分钟的 CPU 时间与关着时相差不到 1%. Android 9 及以下 (在 API 27 模拟器上确认) 两个应用不能同时录音, 插件只在监听开始或恢复时让出.

******

### 常见问题

******

#### 识别与合成需要联网吗?

不需要. 模型下载完成后, 全部计算都在设备上进行, 音频不会上传. 只有下载模型与刷新模型目录时才会联网.

#### 为什么由插件自己申请麦克风权限?

录音在插件进程内完成, 音频不经过 AutoJs6 传输. AutoJs6 绑定插件时会传递前台能力, 插件在麦克风会话期间还会持有麦克风前台服务, 因此会话开始后 AutoJs6 退到后台或熄屏也能继续听写. 首次使用前请在插件界面授予麦克风权限.

#### 应该安装哪个安装包?

大多数手机选择 `arm64-v8a`. 不确定设备 ABI 时安装 `universal`, 它适用于全部设备, 但体积更大.

#### 为什么系统设置里试听没有声音, 或者引擎显示缺少语音数据?

引擎只报告已安装的合成模型所覆盖的语言. 没有安装合成模型, 或已安装的模型不覆盖设备语言时, 系统会显示缺少语音数据, 试听与语速设置也可能不可用. 在插件首页下载一个覆盖设备语言的合成模型后重新打开系统设置即可; 试听使用该语言的默认语音, 可以在插件设置的合成组中更改.

#### 其他应用能用 3-Macaw Speech 做语音输入吗?

可以. 安装识别模型并授予麦克风权限后, 调用系统语音输入的应用 (例如 3-Stove Agent 的麦克风按钮) 会打开 3-Macaw Speech 的弹层. 设备上还装有 Google 等语音输入应用时, Android 会询问用哪一个, 并可记住选择. 不想让其他应用看到这个入口时, 在设置的识别组中关闭作为系统语音输入开关.

#### 怎样把 3-Macaw Speech 设为默认数字助理?

打开 3-Macaw Speech 的设置, 点按识别组中的数字助理, 系统会打开相应的设置页, 在其中把 3-Macaw Speech 选为数字助理应用 (部分系统的页面名称略有不同). 之后长按电源键或 Home 键, 或使用助理手势, 即可听写. 如果手机的电源键已设为其他功能, 可改用 Home 键或助理手势.

#### 常驻唤醒为什么让麦克风指示灯一直亮, 耗电多少?

持续监听唤醒词需要一直录音: Android 12 起只要有应用在录音, 状态栏就会一直显示麦克风指示灯 (绿点), 应用无法隐藏; 系统里低功耗, 不亮指示灯的热词通道只开放给预装的系统助理, 第三方应用即使被选为默认数字助理也用不了. 所以常驻唤醒默认关闭, 开启后一直显示绿点与一条常驻通知 (可在通知中直接关闭). 实测 Sony XQ-DQ72 熄屏 30 分钟, 开启时 Android 估算本插件耗电约 17 mAh (约为电池容量的 0.4%), 关闭时几乎为 0. 估算的大部分算在录音本身上: 默认开启的省电模式 (只在听到说话声或其他声音时运行唤醒词模型) 让插件的 CPU 时间少一半 (周围一直有声音时) 到九成 (安静时), 估算耗电只少约 1 mAh. 声音很轻的唤醒词在省电模式下可能听不到, 这时可在设置中关掉省电模式. 建议只在需要时开启: 把监听时长设为 10, 30 或 60 分钟, 或打开只在充电时监听 (拔掉电源时暂停, 接上后继续); 不常用时, 磁贴, 小部件, 悬浮麦克风等触发式入口平时不录音.

#### 为什么听到唤醒词后只出现 "点此说话" 通知?

Android 10 起, 后台应用只有在是默认数字助理, 或者获得了在其他应用上层显示的权限时, 才能直接打开界面. 3-Macaw Speech 不是默认数字助理时, 开启常驻唤醒会询问一次悬浮窗权限; 不授予时, 听到唤醒词后发出一条 "点此说话" 通知, 点按即打开弹层, 1 分钟后自动撤销. 想让唤醒词直接打开弹层, 可以把 3-Macaw Speech 设为默认数字助理, 或在系统设置中允许它在其他应用上层显示.

#### 怎样让唤醒词运行脚本或触发 AutoJs6 的任务?

在设置 > 常驻唤醒 > 唤醒词中, 每个词 (至多 10 个) 可以选择命中后的动作. "运行脚本": 填写脚本的绝对路径或点 "选择文件", 可附带一段参数; AutoJs6 6.8.1 起脚本在后台和锁屏时直接运行, 在脚本中用 `engines.myEngine().execArgv` 读取 `keyword` (唤醒词), `matchedText`, `arguments` (参数), `timeMillis` 与 `source` (`"resident-wake"`); 更早的 AutoJs6 像听写弹层一样打开脚本, 不允许时发 "点击运行脚本" 通知. "发系统广播": 在 AutoJs6 中新建一个由广播触发的定时任务, 动作填 `org.autojs.plugin.speech.action.RESIDENT_HIT` (脚本中也可以写 `tasks.addIntentTask({ path: "/sdcard/脚本/唤醒.js", action: "org.autojs.plugin.speech.action.RESIDENT_HIT" })`), 唤醒词命中时任务脚本即运行, 用 `engines.myEngine().execArgv.intent.getStringExtra("keyword")` 读取唤醒词 (还有 `matchedText` 与 `timeMillis`). 脚本也可以用 `speech.resident.set()` 设置这些规则, 用 `speech.resident.on("hit", ...)` 监听每一次命中.

#### 为什么开启常驻唤醒时提示需要先关闭 3-Stove Agent?

3-Macaw Speech, 3-Stone AI 与 3-Stove Agent 的常驻监听互斥: 一部手机同一时刻只能有一个应用常驻监听, 否则它们会争用麦克风. 其中一个开着时, 另一个的开关会说明是谁在监听, 并可直接打开对方的设置去关闭. 重启或更新后, 常驻唤醒不会自动开始录音: 开关仍开着时会发一条 "点此恢复常驻唤醒" 通知, 点按或打开 3-Macaw Speech 的首页, 设置页都会恢复; 监听时长在此期间已到则直接关闭.

#### 怎样让常驻唤醒只响应自己的声音?

打开 3-Macaw Speech 的设置, 在常驻唤醒组中点按 "说话人", 按提示下载说话人识别模型 (约 26.5 MB), 再点按 "添加说话人", 输入名字后跟读屏幕上的 3 句话, 每句约 4 秒; 家人也可以各自注册. 然后打开 "只听主人": 听到唤醒词时, 插件取唤醒词前约 2 秒的录音与已注册的声纹比对, 任一位相符 (分数达到 0.50) 就打开弹层, 否则当作没听到 (不打开弹层, 也不发通知). 在 "说话人" 页点按 "试验证" 可以查看自己的分数. 说话声太小, 周围很吵或换了麦克风 (例如耳机) 时可能被误拒, 这时可以在相同的环境下追加录音. 这项功能用来避免身边的人误触发, 不是安全验证: 播放已注册者的录音也可能通过.

#### AI 助手怎样通过 3-Macaw Speech 听和说?

需要 AutoJs6 6.8.0 及以上与 MCP Server 插件. 3-Macaw Speech 是官方插件, `speech_listen`, `speech_speak` 与 `speech_transcribe` 默认出现在 MCP Server 的工具列表中 (可在 MCP Server 设置的 "插件提供的工具" 中关闭); `speech_synthesize` 会写入文件, 还要打开该组的第二个开关, 未指定位置时文件保存在 AutoJs6 工作目录的 plugin-outputs/speech 下. `speech_listen` 每次听一句话 (最长 60 秒): 能直接录音时 (例如开着常驻唤醒, 3-Macaw Speech 是默认数字助理或已获得悬浮窗权限) 立即开始, 否则手机上出现一条 "点此说话" 通知, 1 分钟内点按后开始. 听写期间其他应用的常驻监听暂时让出, 听完自动恢复; 已有听写在进行时返回 BUSY, 缺少麦克风权限或识别模型时返回 NOT_READY (打开插件首页处理即可). `speech_speak` 有该语言的 3-Macaw Speech 语音时用它朗读, 否则用系统语音.

#### 不长按电源键, 还有哪些方式打开听写弹层?

打开 3-Macaw Speech 的设置, 在触发方式组中设置: 快速设置磁贴, 点按添加 (Android 13 起由系统确认, 更早的版本按提示手动添加), 之后下拉快速设置点语音指令; 桌面小部件与快捷方式, 把按一下说话小部件放到桌面, 或长按应用图标选择语音指令; 悬浮麦克风, 打开开关并授予悬浮窗权限, 屏幕边缘会出现可拖动的麦克风按钮; 按键触发, 在系统无障碍设置中开启 3-Macaw Speech 按键触发, 默认长按音量下键约 0.8 秒, 可改为长按音量上键或双击音量下键. 这些入口都打开与数字助理相同的弹层, 说完后选择接收文字的应用; 3-Macaw Speech 是默认数字助理时经助理会话打开, 不是时直接打开同款弹层.

#### 按键触发为什么需要无障碍服务, 安全吗?

Android 只允许无障碍服务在系统处理之前拿到实体按键, 所以按键触发是一个无障碍服务. 它只申请过滤按键, 不订阅任何界面事件, 不能读取屏幕内容, 也不能执行手势; 只拦截所选的音量键, 短按照常调节音量, 熄屏, 来电或通话时不拦截. 开关是灰色时 (Android 13 起通过安装包安装的应用), 先打开 3-Macaw Speech 的应用信息页, 在菜单中选择允许受限制的设置.

#### 蓝牙耳机的语音键能打开听写弹层吗?

能. 3-Macaw Speech 应答蓝牙服务发出的语音命令请求 (VOICE_COMMAND), 长按耳机的语音键或触控区即打开听写弹层. Android 12 起, 弹层第一次会询问附近的设备权限. 允许后 3-Macaw Speech 接管耳机的语音识别: 用耳机麦克风收音, 每次按键都有效. 不允许时用手机麦克风收音, 部分耳机 (例如 Sony WF-1000XM4) 会隔一次按键才打开弹层. 手机上还有其他应用应答语音命令 (Google 应用, 厂商助理) 时, 系统会先让你选择; 实测 HyperOS 的选择器在选中 3-Macaw Speech 后没有反应, 这是系统选择器的问题. 不想使用时, 在设置的触发方式组中关闭耳机语音键.

#### 下载模型失败怎么办?

插件优先从 AutoJs6 共享资源仓库的 GitHub 发布下载, 失败时自动改用 sherpa-onnx 的上游地址, 中断的下载可以继续. 无法访问 GitHub 时, 可以在其他设备下载模型归档 (模型目录中的镜像或上游地址), 再通过首页的导入本地模型导入; 与目录一致的文件会按目录模型登记.

#### 模型占用多少空间, 怎样释放?

各模型安装后的大小见上文模型表. 首页可以删除不再需要的模型; 设置中的回收未引用的文件会删除不再需要的下载文件, 导入副本与中断的安装, 已安装的模型与暂停的下载会保留. 卸载插件会删除全部模型.

#### 脚本第一次听写为什么要等一两秒, 能更快吗?

插件按设置中的 "空闲模型释放" (默认 5 分钟) 卸载不用的模型, 系统也可能关闭插件, 之后的第一次听写要先加载模型 (较新的手机约 0.6 到 1.4 秒, 低端手机可达 4 秒). AutoJs6 6.8.1 起, 在脚本开头调用 `speech.prepare()` 把加载提前到脚本开头, 之后的听写立即开始; 隔一段时间还要听写时, 给 `speech.listen` 加上 `keepLoaded: true` (或保留的分钟数). 也可以把 "空闲模型释放" 设为 "不释放", 代价是插件一直占用这部分内存 (每个模型约为其安装大小).

#### 识别结果为什么没有标点?

流式 Zipformer 模型只输出文字, 不加标点. SenseVoice 模型按语音段识别, 会加标点并报告语种, 适合需要完整句子的场合: 在脚本中以 `model` 选项指定它, 或在设置中把它设为默认识别模型.

#### 唤醒词怎么写, 为什么没有被唤醒?

直接写关键词原文: 中文按常用读音拼写为拼音, 英文单词按模型词典拼写 (不在词典中的单词会被拒绝), 多音字可以直接写模型的拼音 token 来指定读音. 三到四个音节, 不常见的词组更不容易误唤醒. 每个关键词可以设置 `threshold` (越低越容易唤醒) 与 `boost`. 先在试听试说页的唤醒词试验中试一试, 再写进脚本.

#### 为什么 APK 按 GPL-3.0 传播, 源码在哪里?

插件自身的代码使用 MPL-2.0. sherpa-onnx 官方 Android 库静态链接了 eSpeak NG (GPL-3.0-or-later), 所以 APK 整体按 GPL-3.0-or-later 传播. 每个发行版都附有对应源码归档 (sherpa-onnx 的源码与构建脚本及其全部依赖), 文件名含 `corresponding-source`, SHA-256 列在 `SHA256SUMS` 中; 插件源码就是本仓库在发行标签处的内容.

******

### 权限与安全

******

插件在设计上尽量收窄权限面:

- 麦克风: 只在听写, 唤醒词, 试听试说与开启常驻唤醒期间录音, 会话结束或脚本退出后立即释放麦克风.
- 网络: 只用于下载模型与刷新签名的模型目录, 识别与合成不联网.
- 存储: 模型保存在插件私有目录; 导入本地模型与在试听试说页识别文件都通过系统文件选择器选择, 识别结果也由你选位置保存, 因此不申请存储权限. 最近一次识别结果留在插件缓存里, 可在页面上清除.
- 受保护的入口: 能力服务与激活入口均受 AutoJs6 插件权限 (`org.autojs.permission.PLUGIN`) 保护, 第三方应用无法直接调用; 系统 TTS 引擎及其语音检查, 示例文本与设置入口按 Android 的约定对所有应用开放, 只提供语音合成.
- 系统语音输入: 与系统 TTS 引擎一样向所有应用开放; 只在弹层显示时录音, 只返回识别出的文字, 可在设置中关闭.
- 数字助理: 不读取屏幕内容, 未开启常驻唤醒时不在后台收音; 只在弹层显示时录音, 识别出的文字只在你点按应用按钮或复制时离开弹层 (锁屏时需先解锁). 语音识别服务只为本身持有麦克风权限的应用识别.
- 触发式入口: 磁贴, 小部件, 快捷方式, 悬浮麦克风, 按键触发与耳机语音键本身都不录音, 只负责打开听写弹层. 按键触发是只过滤按键的无障碍服务: 不读取屏幕内容, 不执行手势, 只拦截所选的音量键 (短按照常调节音量, 熄屏, 来电或通话时不拦截). 悬浮麦克风需要悬浮窗权限, 以一条静默通知保持显示; 开机自启只用于在重启后恢复已开启的悬浮麦克风. Android 12 起耳机语音键需要附近的设备权限, 只在耳机打开的弹层中询问: 只用于让蓝牙服务把语音识别交给弹层并接通耳机麦克风, 不扫描设备, 不读取位置.
- 常驻唤醒: 默认关闭, 只能在插件界面中或由 AutoJs6 脚本 (`speech.resident.enable()`) 开启 (重启或更新后需要点按通知恢复, 不会自动录音). 唤醒词在本机检测, 音频不保存也不上传, 识别出的文字不写日志; 开启期间一直录音, 麦克风指示灯常亮, 常驻通知可直接关闭. 唤醒词的 "运行脚本" 与 "发系统广播" 动作只交给 AutoJs6, 其他应用收不到 (除非在设置中打开 "广播也发给其他应用"). 与 3-Stone AI, 3-Stove Agent 的常驻监听互斥, 系统同一时刻只允许一个.
- 声纹: 插件不保存注册用的录音, 只保存由它算出的声纹; 声纹只存在插件私有目录, 不上传, 不能导出也不能导入, 脚本与插件工具只拿到名字, 分数与是否相符. 在 "说话人" 页可逐个删除; 清除 3-Macaw Speech 的数据或卸载插件会删除全部声纹. "只听主人" 比对的唤醒词前约 2 秒录音只在内存中处理, 不保存.
- 插件工具: 工具服务同样受 AutoJs6 插件权限保护, 只有 AutoJs6 能直接调用. `speech_listen` 每次只录一句话, 录音期间有通知 (Android 12 起还有麦克风指示灯); `speech_transcribe` 只读取 AutoJs6 交来的那一个文件, `speech_synthesize` 把音频交回 AutoJs6 写到指定位置. 识别与朗读的文字都不写日志. 三个分析工具同样只读取 AutoJs6 交来的那一个文件, `speech_diarize` 认人时只返回名字与分数, 不含声纹.

******

### 插件接口

******

以下信息面向 AutoJs6 宿主与插件开发者, 宿主通过这些标识发现插件并完成能力协商:

```text
application id: io.github.supermonster003.autojs6.plugin.three.macaw.speech
plugin id: three-macaw-speech
engine: speech
variant: default
info service: org.autojs.plugin.INFO (category three-macaw-speech)
capability service: org.autojs.plugin.SPEECH (category speech)
wake action: org.autojs.plugin.action.WAKE
tool service: org.autojs.plugin.TOOL_PROVIDER (short name speech: listen, speak, transcribe, synthesize, speaker_verify, speaker_identify, diarize, detect_language, tag; AutoJs6 6.8.0+)
minimum host build: 5456
native libraries: libsherpa-onnx-jni.so, libonnxruntime.so (sherpa-onnx 1.13.8; arm64-v8a, armeabi-v7a, x86_64, x86)
```

******

### 致谢

******

3-Macaw Speech 建立在以下开源项目, 模型与数据之上, 感谢它们的作者与维护者:

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 与 [k2-fsa (新一代 Kaldi)](https://github.com/k2-fsa) 团队: 识别, 唤醒词, 语音活动检测与合成的运行时, 各模型的 ONNX 导出与 Android 库 (Apache-2.0).
- [icefall](https://github.com/k2-fsa/icefall) 训练的模型: Zipformer 流式识别模型 (中英双语 pfluo, 英文 Zengwei, 中文 2025 yuekai, 法语 shaojieli, 韩语 johnBamma), 开放词表唤醒词模型 (pkufool), 以及 k2-fsa 的 AISHELL-3 VITS 与标贝 Matcha-TTS 合成模型.
- [Vosk](https://huggingface.co/alphacep/vosk-model-small-streaming-ru) (Alpha Cephei): 俄语小型流式识别模型 (Apache-2.0).
- [SenseVoice](https://github.com/FunAudioLLM/SenseVoice) (FunAudioLLM / 阿里巴巴, FunASR 模型许可 1.1): 多语种离线识别模型.
- 标点模型: [FunASR](https://github.com/modelscope/FunASR) (阿里巴巴达摩院) 的 CT-Transformer 中英文标点模型, 以及 [Edge-Punct-Casing](https://github.com/frankyoujian/Edge-Punct-Casing) (frankyoujian) 的英文标点与大小写模型 (均为 Apache-2.0).
- [MeloTTS](https://github.com/myshell-ai/MeloTTS) (MyShell.ai, MIT), [Kokoro v1.1](https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh) (hexgrad, Apache-2.0, 中文录音由 LongMaoData 授权) 与 [Piper](https://github.com/rhasspy/piper) (Michael Hansen / rhasspy, MIT) 合成模型, [HiFi-GAN](https://github.com/jik876/hifi-gan) 声码器 (MIT). 法语 siwis, 西班牙语 davefx, 德语 thorsten 与俄语 denis 声音来自 [piper-voices](https://huggingface.co/rhasspy/piper-voices) (MIT), 均由英文 lessac 声音微调. 默认中文音色 [Matcha-TTS zh-en](https://modelscope.cn/models/dengcunqin/matcha_tts_zh_en_20251010) 及其 Vocos 声码器来自 dengcunqin (Apache-2.0).
- 训练数据: [LibriSpeech](https://www.openslr.org/12/) (CC BY 4.0), [AISHELL-3](https://www.openslr.org/93/) (Apache-2.0), [标贝中文标准女声音库](https://www.data-baker.com/open_source.html) (仅限非商业用途), Lessac Technologies 的 Blizzard 2013 数据 (仅限研究) 与 [LJ Speech](https://keithito.com/LJ-Speech-Dataset/) (公有领域). 1.2.0 新增的法语, 韩语与 Piper 模型另用到 [Common Voice](https://commonvoice.mozilla.org/) 12 法语 (CC0), [KsponSpeech](https://aihub.or.kr/aihubdata/data/view.do?currMenu=115&topMenu=100&aihubDataSe=realm&dataSetSn=123) (AI Hub, 只向韩国国民开放申请), [SIWIS 法语语音合成库](https://datashare.is.ed.ac.uk/handle/10283/2353) (CC BY 4.0, SIWIS database, University of Edinburgh and partners), [Thorsten-Voice](https://github.com/thorstenMueller/Thorsten-Voice) (CC0) 与 [NabuCasa voice-datasets](https://github.com/NabuCasa/voice-datasets) 的 davefx 和 denis 录音 (CC0).
- 1.3.0 新增的模型: [NVIDIA NeMo](https://huggingface.co/nvidia/stt_es_fastconformer_hybrid_large_pc) 的西班牙语 FastConformer (CC-BY-4.0; 训练数据为 Common Voice 12 (CC0), Multilingual LibriSpeech (CC BY 4.0), VoxPopuli (CC0) 与 Fisher Spanish (LDC)), 八语流式模型 [PengChengStarling](https://github.com/yangb05/PengChengStarling) (Apache-2.0), [Kokoro v1.0](https://huggingface.co/hexgrad/Kokoro-82M) (hexgrad, Apache-2.0), OpenVoiceOS 的阿拉伯语 [dii](https://huggingface.co/OpenVoiceOS/phoonnx_ar-SA_dii_espeak) 与 [miro](https://huggingface.co/OpenVoiceOS/phoonnx_ar-SA_miro_espeak_V2) 声音 (以 [phoonnx](https://github.com/TigreGotico/phoonnx) 用 TigreGotico 的合成语音数据训练), 以及 Mycroft [Mimic 3](https://github.com/MycroftAI/mimic3-voices) 的韩语 KSS 声音 (CC0; 训练数据为 [KSS 数据集](https://www.kaggle.com/datasets/bryanpark/korean-single-speaker-speech-dataset), CC BY-NC-SA 4.0).
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT) 推理引擎, [silero VAD](https://github.com/snakers4/silero-vad) (MIT) 语音活动检测模型, [eSpeak NG](https://github.com/espeak-ng/espeak-ng) (GPL-3.0-or-later) 与 [piper-phonemize](https://github.com/rhasspy/piper-phonemize) (MIT) 音素转换, [pinyin-data](https://github.com/mozillazg/pinyin-data) (mozillazg, MIT) 中文唤醒词读音表.

******

### 开发路线图

******

功能规划, 设计决策与完成情况以可勾选清单维护在 ROADMAP.md 中. 未勾选条目表示规划意向, 不代表当前版本能力.

- [查看 ROADMAP.md](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/ROADMAP.md)

******

### 发行历史

******

#### v1.7.0

_2026/12/04_

- `提示` 推荐标记有变化: 没有在设置中指定默认合成模型, 又装有多个合成模型的设备, 默认音色可能改变 (例如变为 Kokoro). 可在设置的合成组指定默认模型与语音, 已指定的不受影响
- `新增` 新增合成模型 tts.matcha.icefall.zh-en (Matcha-TTS, 中英文, 16 kHz), 一个清晰响亮的女声, 作为推荐的默认中文音色: 没有在设置中指定默认模型时, 下载后系统文字转语音引擎, speech.speak() 与 speech.synthesize() 的中文都使用它. AISHELL-3 与 MeloTTS 不再标注推荐
- `新增` 常驻唤醒词开着时, 别的应用 (例如输入法的语音输入, 录音机) 开始录音, 插件会暂停监听并让出麦克风, 对方停止约 2 秒后继续, 让出期间通知写明 "别的应用正在录音". 此前这段时间插件仍在录音: Android 10 及以上收到的是静音, Android 9 及以下别的应用打不开麦克风. 默认开启, 可在设置中关闭 "别的应用录音时让出麦克风". Android 9 及以下的系统看不到别的应用中途开始录音, 只在监听开始或恢复时让出
- `新增` 脚本可以暂停与恢复唤醒词监听, 把麦克风交给别的应用: 唤醒会话的 pause() / resume(), 常驻唤醒词的 speech.resident.pause() / resume() (脚本结束时自动恢复); speech.wake() 的 autoYield 选项让唤醒会话在别的应用录音时自动让出, 以 background: true 打开的会话不传此选项时跟随设置中的 "别的应用录音时让出麦克风". 需要 AutoJs6 6.8.1 或更高版本 (尚未发布)
- `新增` 语音识别可以给出每个字词的时间, 用来制作字幕: 脚本的 speech.recognize(), speech.recognizeAsync() 与 speech.listen() 加上 timestamps: true 选项 (speech.wake() 写在 thenListen 中) 后, 识别结果的每一段与每个 final 事件都带上每个字词的开始与结束时间 (words). 插件模型目录中的识别模型都提供时间, 不提供时间的模型照常识别并给出警告; 开始时间来自模型, 结束时间是推算的 (约有 0.3 秒偏差). 需要 AutoJs6 6.8.1 或更高版本 (尚未发布)
- `修复` 中文句子里的百分数, 温度与带千分位逗号的数字读错 (例如 "85%" 读成 "85" 或夹杂英文 percent, "26°C" 漏读单位, "2,500" 读成两个数). 现在按中文习惯读作 "百分之八十五", "二十六摄氏度", "二千五百"
- `修复` 插件外观与系统深浅色不同时 (例如系统是浅色, 插件跟随 AutoJs6 用深色), 冷启动的启动画面先按系统的深浅色显示, 打开后再跳成插件的外观. 现在插件会把外观告诉系统, 在 Android 12 及以上从安装后的第二次启动起, 启动画面直接使用插件的外观 (Android 11 及以下的启动画面仍按系统深浅色). AutoJs6 的夜间模式设为跟随系统时, 系统切换深浅色之后, 启动画面也随之改变, 不会仍按切换前的深浅色显示
- `优化` 所有合成模型的输出统一到相同的响度 (-18 LUFS), 并限制峰值, 不会削波. 此前各模型的音量相差很大, 例如 AISHELL-3 与 MeloTTS 比新的默认中文音色轻约 10 dB, 在同样的媒体音量下很难听清
- `优化` 设置页的 "语速" 一行同时显示试听试说页的语速与系统朗读语速, 下面新增 "系统朗读语速" 一行: 系统语速不是 1.0 倍时用警告图标与红字提醒, 点按打开系统的 "文字转语音输出" 设置 (打不开时改为打开系统设置并提示去哪里找), 返回后自动刷新. 经系统朗读且没有自设语速的应用都按系统语速朗读, 此前设置页只显示试听试说页的语速, 系统语速调快后听起来太快却看不出原因
- `优化` 别的应用正在录音, 插件打不开麦克风或收到静音时, 听写弹层, 试用页与脚本的报错改为说明 "别的应用正在录音", 不再笼统地报告引擎失败或没有录音权限. AutoJs6 6.8.1 起脚本得到错误代码 MICROPHONE_BUSY; 较早的 AutoJs6 仍得到原来的代码, 只是说明文字改了
- `优化` 指向 autojs6.com 的链接改为 GitHub 上的地址 (该域名将于 2027 年 3 月到期)

#### v1.6.3

_2026/11/30_

- `修复` 外观跟随 AutoJs6, 而系统的语言或夜间模式与 AutoJs6 不同时, 打开或回到插件界面, 以及在设置中更改外观后, 界面偶尔先按系统的语言与夜间模式显示一下 (例如闪过一次黑色背景) 再变回来; 在设置中确认更改外观后, 选择对话框现在先关闭再刷新界面, 不再在刷新后的界面上停留约两秒
- `修复` 使用离线识别模型 (例如 SenseVoice) 听写时, 说话声音偏小或离手机稍远, 一句话开头的一两个字常常识别不到 (例如 "返回测试" 识别成 "回测试"). 现在每段语音会连同它之前约 1 秒的声音一起识别, 转写音频文件时也是如此. 其他应用 (例如 3-Stone AI) 发起的听写, 现在在麦克风真正开始录音之后才告知对方已就绪

#### v1.6.2

_2026/11/20_

- `优化` 发行历史页改为按版本展开或收起: 收起时显示日期与各类别的条目数, 展开后每个类别只标注一次, 可一次展开或收起全部, 打开时展开最新版本; 页面标题由 "版本历史" 改为 "发行历史", 子标题为插件名称, 设置页 "关于" 分区与更新对话框中的入口也随之改名

##### 更多发行历史可参阅

* [CHANGELOG.md](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/app/src/main/assets/doc/CHANGELOG-zh-Hans.md)

******

### 构建

******

本节面向希望从源码构建插件的开发者.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:appendDigestToReleasedFiles
py .python\generate_markdown.py --check
py .python\generate_icon_studio.py --check
py .python\verify_native_alignment.py --check
py .python\check_repository.py
py -I .python\corresponding_source.py build --downloads <directory outside the repository>
```

******

### 许可

******

插件源码使用 [Mozilla Public License 2.0](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/LICENSE). sherpa-onnx 官方 Android 库 (Apache-2.0) 静态链接了 eSpeak NG 与 UCD Tools, 二者使用 GNU GPL 3.0 或更新版本, 因此发布的 APK 整体按 GPL-3.0-or-later 传播 (MPL-2.0 第 3.3 节允许这种组合), 不提供任何担保. 每个发行版附有对应源码 `autojs6-plugin-three-macaw-speech-corresponding-source-sherpa-onnx-v1.13.8-ac68c80b.tar`: sherpa-onnx 1.13.8 的源码与构建脚本, 以及构建时按 URL 与 SHA-256 固定的全部依赖归档; 其 SHA-256 列在发行版的 `SHA256SUMS` 中, 可以用 `.python/corresponding_source.py` 重新生成与校验. ONNX Runtime 与 silero VAD 使用 MIT 许可, 各模型的许可见上文模型表. 插件的关于页可以查看许可全文与第三方声明.

- [第三方声明 (THIRD_PARTY_NOTICES.md)](https://github.com/SuperMonster003/AutoJs6-Plugin-Three-Macaw-Speech/blob/master/THIRD_PARTY_NOTICES.md)

******

### 相关链接

******

- AutoJs6 项目: https://github.com/SuperMonster003/AutoJs6
- AutoJs6 文档: speech 模块: https://supermonster003.github.io/AutoJs6-Documentation/#/speech
- sherpa-onnx 项目: https://github.com/k2-fsa/sherpa-onnx
