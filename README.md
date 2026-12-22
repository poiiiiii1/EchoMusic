# 回声 EchoMusic

在 Minecraft 里扫码登录网易云音乐、搜索点歌、同步收听和显示歌词。Paper 插件负责全服队列和播放进度，Fabric 模组绘制游戏内播放器并播放音频。

## 安装

1. 将安装包里 `server/plugins` 下的 EchoMusic 插件放进 Paper 的 `plugins` 目录，移走旧版 EchoMusic 后重启。服务器需要 Node.js 20 或更新版。若插件找不到 Node.js，可在 `plugins/EchoMusic/config.yml` 的 `node` 填写程序路径。
2. 玩家在对应的 Minecraft Fabric 实例里安装 Fabric API，再从 `client` 选取与游戏**完整版本号**相同的一份 EchoMusic 模组，放进 `mods`。用安装包的 `版本清单.md` 核对 Minecraft、Fabric API 和 Java 版本。
3. 进入服务器，按 **F8** 或输入 **`/music`**。网页服务默认关闭，二维码、操作和音频播放都可以在游戏内完成。

未装模组的玩家也可以用服务端菜单点歌及查看歌词。ItemsAdder 提供可选物品栏皮肤，安装方式是把 `optional/ItemsAdder/contents/echomusic` 合并到 `plugins/ItemsAdder/contents`，执行 `/iazip` 后更新资源包。Fabric 播放器无需 ItemsAdder。

本机调试环境使用 **Paper 1.21.1** 和 PCL 的 **1.21.1-Fabric 0.20.1** 实例。游戏窗口需要重启一次以加载更新。调试服监听本机的 `127.0.0.1:25565`，关闭前运行调试服目录内的 `EchoMusic-Stop.bat`，让 Paper 保存世界。

## 播放器

- **全服同步**。搜索歌名，在结果中点「点歌」。装了模组、有播放权限的玩家跟随同一歌曲和进度，中途进服也能加入。点歌人或管理员可以暂停或切歌，其他玩家可投票切歌。左侧「本机静音」只影响自己。
- **耳机模式**。进入「播放设置」选择「耳机模式」，搜歌后点结果右侧的「播放」。个人播放、暂停和进度都只在本机生效。用「回到全服」重新跟随当前全服进度。
- **音质**。在「播放设置」选择 128、192 或 320 kbps，播放中也可切换。切换会请求新的 MP3 音源并从当前时间附近继续。选项表示请求的码率，界面同时显示服务返回的实际码率。切换时可能短暂缓冲。
- **歌词与动画**。打开「外观与位置」，可以选雾紫、薄荷、蜜桃、夜海、曜金主题，切换滚动、单行、逐字或唱片歌词，调整大小、背景浓度及开合动画。逐字高亮按两行的时间间隔估算。
- **摆放歌词**。点「拖动定位」后在游戏画面上拖动。方向键微调，按住 Shift 加快，回车保存，Esc 取消。「底部居中」可归位。外观和音质偏好按角色保存在客户端 `config/echomusic/<UUID>.json`。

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

在游戏内点击「扫码登录」，用网易云音乐 App 扫码确认。连接可信的服务器后再登录。账号授权临时放在服务器内存，离服或退出时清除。会员状态读取网易云返回的权益，可在账号界面刷新。每位听众使用自己的实际播放权益，会员歌曲不会借用其他玩家的账号。可用曲目、码率和地区由网易云确定。

## 构建和验证

- `./build.ps1` 构建 Paper 插件，需要可用的本地 Paper 服务端库。
- `./fabric/build.ps1` 构建 1.21.1 模组，需要已启动过一次的 Fabric 实例。可用 `-MC` 和 `-Instance` 指定目录和实例。
- `node tools/prepare-fabric.cjs` 准备构建所需的游戏与 API 依赖。先完成上一步，并用 JDK 25 运行 `node tools/fabric-versions.cjs`，输出各游戏版本的独立模组。
- `node --test tests/radio.test.cjs` 检查共享与个人播放、播放权益和歌词。运行 `./tools/compat.ps1` 执行 Paper API 编译检查。版本清单区分编译通过与实机验证。

播放器使用第三方 NeteaseCloudMusicApi。客户端含 JLayer 1.0.1 MP3 解码器，许可证和对应源码在安装包 `licenses` 内。
