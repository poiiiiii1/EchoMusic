# 回声 EchoMusic

在 Minecraft 里扫码登录网易云音乐、浏览账户歌单、搜索点歌、同步收听和显示双语歌词。Paper 插件负责全服队列和播放进度，Fabric 模组绘制游戏内播放器并播放音频。

## 安装

1. 将安装包里 `server/plugins` 下的 EchoMusic 插件放进 Paper 的 `plugins` 目录，移走旧版 EchoMusic 后重启。服务器需要 Node.js 20 或更新版。若插件找不到 Node.js，可在 `plugins/EchoMusic/config.yml` 的 `node` 填写程序路径。
2. 玩家在对应的 Minecraft Fabric 实例里安装 Fabric API，再从 `client` 选取与游戏**完整版本号**相同的一份 EchoMusic 模组，放进 `mods`。用安装包的 `版本清单.md` 核对 Minecraft、Fabric API 和 Java 版本。
3. 进入服务器，按 **F8** 或输入 **`/music`**。网页服务默认关闭，二维码、操作和音频播放都可以在游戏内完成。

未装模组的玩家也可以用服务端菜单点歌及查看歌词。ItemsAdder 提供可选物品栏皮肤，安装方式是把 `optional/ItemsAdder/contents/echomusic` 合并到 `plugins/ItemsAdder/contents`，执行 `/iazip` 后更新资源包。Fabric 播放器无需 ItemsAdder。

本机调试环境使用 **Paper 1.21.1** 和 PCL 的 **1.21.1-Fabric 0.20.1** 实例。游戏窗口需要重启一次以加载更新。调试服监听本机的 `127.0.0.1:25565`，关闭前运行调试服目录内的 `EchoMusic-Stop.bat`，让 Paper 保存世界。

## 播放器

- **全服同步**。在歌曲或歌单曲目旁点「点歌」加入队列。「正在播放」和「全服队列」会显示点歌人的 Minecraft 名称。装了模组、有播放权限的玩家跟随同一歌曲和进度。点歌人或管理员可以暂停或切歌，其他玩家可投票切歌。「本机静音」只影响自己。
- **耳机模式**。进入「播放设置」选择「耳机模式」，搜歌后点结果右侧的「播放」。个人播放、暂停和进度都只在本机生效。切回「全服同步」可跟上当前全服进度。
- **歌单与联想**。「搜索」可切换歌曲和公开歌单。输入后等待片刻，点击搜索框下的关键词可直接搜索。登录后在「我的歌单」查看创建或收藏的歌单，翻页浏览歌曲。歌单曲目使用当前收听模式播放。「最近播放」保存在本次连接，可在界面清除。
- **推荐和评论**。「正在播放」显示网易云推荐歌单，点击卡片可以浏览曲目。点击底部封面或歌曲名可打开歌词。当前歌曲的「歌曲评论」支持查看热评和最新评论，点击一条评论可展开全文。
- **音质**。「播放设置」提供标准、较高、极高、无损、Hi-Res、高清臻音、沉浸环绕声、臻音全景声、杜比全景声和超清母带。播放中可切换，播放器显示服务返回的实际档位及码率。音源请求失败或解码失败时会尝试较低档位，所选偏好会保留。能否获得所选档位取决于网易云曲库和当前账号的授权。
- **歌词与动画**。「外观与歌词」可选择雾紫、薄荷、蜜桃、夜海、曜金及 Windows 浅色和深色。歌词样式包括滚动、单行、逐字及唱片，原文、译文和双语顺序可独立选择。逐字高亮按两行的时间间隔估算，译文由网易云曲目提供。主题、歌词、模式和音质的选中滑块在相邻选项之间移动。
- **摆放歌词**。点「预览并拖动定位」后在游戏画面上拖动。方向键微调，按住 Shift 加快，回车保存，Esc 取消。「底部居中」可归位。外观和音质偏好按角色保存在客户端 `config/echomusic/<UUID>.json`。

### 本机解码

MP3 可直接播放。FLAC、AAC 及部分空间音源需要安装 FFmpeg。把 FFmpeg 加到 `PATH`，或用环境变量 `ECHOMUSIC_FFMPEG` 指定程序绝对路径。Windows 也支持 `%LOCALAPPDATA%\EchoMusic\ffmpeg\bin\ffmpeg.exe`。调试机已按此路径安装。其他玩家可从 [FFmpeg 下载页](https://ffmpeg.org/download.html) 安装适合自己的构建。

外部解码优先以原采样率、24 位双声道 PCM 交给系统音频设备。设备不接受时会尝试 16 位、必要时调整到 48 kHz。杜比或其他空间档位以实际返回的可解码音源为准，输出使用双声道。

| 命令 | 用途 |
| --- | --- |
| `/music login` | 打开二维码或管理网易云账号 |
| `/music search 关键词` | 打开搜索页面 |
| `/music play 歌曲ID` | 点播到全服队列 |
| `/music queue` | 打开全服待播列表 |
| `/music pause` | 由点歌人或管理员控制全服暂停及继续 |
| `/music skip` | 切歌或投票切歌 |
| `/music lyrics full`、`mini`、`off` | 使用滚动、单行歌词或关闭 |
| `/music status` | 查看服务和队列状态 |
| `/music clear`、`restart` | 管理员清空全服队列或重启听歌进程 |

`echomusic.use` 默认开放给玩家，`echomusic.admin` 默认授予 OP。也可用 `/ncm`、`/echo163` 或 `/wyym`。

## 网易云账号

在游戏内点击「扫码登录」，用网易云音乐 App 扫码确认。连接可信的服务器后再登录。开启记住登录时，服务端按已验证的玩家 UUID 加密保存授权，下次用同一个角色进服即可恢复。点「退出账号」会清除本机保存的授权。网易云授权失效后需要重新扫码。

配置项 `accounts.remember-login` 默认开启，正版验证服务器可直接使用。受保护的代理转发可配置 `accounts.trusted-proxy`。仅监听回环地址的离线调试服，可启用 `accounts.allow-loopback-offline`，只为从本机连接的角色保存登录。普通离线服的登录仅在本次连接内有效。授权文件和加密密钥位于 `plugins/EchoMusic/accounts-v1`，由服主保管。

账号页区分 VIP 黑胶会员、SVIP 超级黑胶会员和权益待确认，可手动刷新。每位听众使用自己的播放权益。账户歌单的读取结果只返回给请求者，只有玩家主动点歌才会把所选曲目加入共享队列。

## 构建和验证

- `./build.ps1` 构建 Paper 插件，需要可用的本地 Paper 服务端库。
- `./fabric/build.ps1` 构建 1.21.1 模组，需要已启动过一次的 Fabric 实例。可用 `-MC` 和 `-Instance` 指定目录和实例。
- `node tools/prepare-fabric.cjs` 准备构建所需的游戏与 API 依赖。先完成上一步，并用 JDK 25 运行 `node tools/fabric-versions.cjs`，输出各游戏版本的独立模组。
- `node --test tests/radio.test.cjs` 检查共享与个人播放、播放权益和歌词。运行 `./tools/compat.ps1` 执行 Paper API 编译检查。版本清单区分编译通过与实机验证。

播放器使用第三方 NeteaseCloudMusicApi。客户端含 JLayer 1.0.1 MP3 解码器，许可证和对应源码在安装包 `licenses` 内。
