# Han1meViewer 网页版

把 `app/` 的 Kotlin / Compose 源码**原样**编译成 Kotlin/Wasm 在浏览器里运行。界面、交互、数据库、解析、设置全部来自 `app/src/main`，构建时自动同步，`app/` 里没有任何改动；上游更新后重新构建即可。

> 与上游一致：请勿公开宣传或公开部署，仅限本机 / 个人使用。

## 运行

需要 Node.js 20+。解压发布包 `Han1meViewer-web.zip`，执行 `start.sh`（Windows 双击 `start.bat`），打开 <http://localhost:8787/>。

浏览器推荐 Chrome / Edge 等较新的 Chromium（需要 WasmGC）。

| 环境变量 | 说明 |
| --- | --- |
| `PORT` / `HOST` | 默认 `8787` / `127.0.0.1` |
| `DATA_DIR` | 把历史、设置、登录状态等存到服务器的这个目录，换设备能接着用；首次打开网页时设置访问密码 |
| `PASSWORD` | 直接指定访问密码，会覆盖网页上设的。监听非本机地址时，它和 `DATA_DIR` 至少要有一个 |
| `HTTPS_PROXY` / `ALL_PROXY` / `NO_PROXY` | 应用内「系统代理」走的线路，支持 `http://`、`socks5://` |
| `ALLOW_PRIVATE=1` | 允许代发到内网地址（默认拒绝） |

为什么要有这个本地服务：浏览器不允许网页跨域读取目标站，也不允许设置 `Cookie`、`Referer`、`User-Agent`，所以请求由它代发。默认不保存任何数据，登录状态、历史、下载都在浏览器里；设了 `DATA_DIR` 才会存到服务器，见下文。

### 放到手机或服务器上用

```bash
HOST=0.0.0.0 DATA_DIR=./data PORT=8787 sh ./start.sh
```

- **资源**：1 核、256 MB 可用内存足够。硬盘约 200 MB（解压后约 82 MB，Node.js 约 118 MB），不含操作系统；`DATA_DIR` 一般只有几 MB。这样的机器只够运行，编译请在别处完成后上传 zip。
- **流量**：图片和视频都由服务中转，看多少走多少，进出各一份。
- **HTTPS**：务必在前面套一层 HTTPS（云平台自带的或反向代理）。没有的话密码会明文传输，浏览器还会禁用选择下载目录、应用锁、复制、通知等能力。用域名访问不需要额外配置。
- **密码**：第一次打开网页时设置，**部署后请马上设置**，在那之前谁先打开谁就能设。忘记时用 `PASSWORD` 指定一个新的再重启，所有设备都要重新登录；之后可以去掉它，密码不变。
- **健康检查**：`/health`，不需要登录。
- **服务器 IP**：机房 IP 可能被目标站拦截或要求验证；Cloudflare 的通行 Cookie 绑定 IP，在自己电脑上通过的验证，服务器上多半不能用。部署前先在服务器上试一下能不能打开目标站。
- **数据**：设了 `DATA_DIR` 时，观看与搜索历史、签到、关键帧、设置和站点登录状态存在服务器上，浏览器里另有一份，断网时先存着，之后补传。下载的影片、下载列表和下载目录仍留在各自的浏览器里。没设 `DATA_DIR` 时全在浏览器里，换域名或设备要用「设置 → 数据」导出备份再导入。备份不含影片文件，但含登录凭据，请妥善保管。
- **多台设备**：同一时间只用一台。别的设备改过数据后，这台会提示刷新；刷新后以服务器上的为准。

### 用 Docker 镜像部署

推送到 `web` 分支后，GitHub Actions 会测试、编译，并发布 `ghcr.io/<用户名>/han1meviewer-web:latest`（amd64 / arm64）。支持 Docker 的平台都能用它，数据在 `/data`，记得挂载，否则重建后会丢：

```bash
docker run -d --restart unless-stopped -p 8080:8080 -v han1meviewer:/data ghcr.io/<用户名>/han1meviewer-web:latest
```

**Unikraft Cloud** 不能直接运行这个镜像，CI 会另外转换并上传到 `<组织>/han1meviewer-web:latest`。仓库里要先设置 Secret `UKC_TOKEN`（访问令牌）和 Variable `UKC_ORG`（组织名），没有时跳过这一步。创建实例时：内存 1 GB，端口 `443:8080/http+tls` 和 `80:443/http+redirect`，挂一个卷到 `/data`（256 MB 足够）。上传新镜像后线上不会自动更新，要把实例的镜像重新设一次再重启。

## 构建

需要 JDK 21，内存建议 16 GB（生产构建约 4 分钟）。

```bash
sh ./gradlew -p web webZip
```

产物在 `web/build/dist/Han1meViewer-web.zip`。

开发时用 `wasmJsBrowserDevelopmentExecutableDistribution`（约 1 分钟），再以 `DIST=web/build/dist/wasmJs/developmentExecutable node web/server/server.mjs` 启动。

运行 app 自带的单元测试（在无头 Chrome 里，需要时用 `CHROME_BIN` 指定浏览器）与本地服务的测试：

```bash
sh ./gradlew -p web wasmJsBrowserTest
node --test web/test/server.test.mjs
```

## 目录

| 路径 | 内容 |
| --- | --- |
| `buildSrc/…/WebPort.kt` | **与 Android 源码的全部差异**：替换掉的文件清单 + 逐条文本补丁。上游改动导致补丁对不上时构建会直接报错并指出位置 |
| `src/shim` | 与 Android / Java / OkHttp / Retrofit / WorkManager 等同包名的最小实现，让原代码不改 import 就能编译 |
| `src/wasmJsMain` | 入口、替换掉的少数文件（播放器内核等）、浏览器侧脚本 |
| `processor` | 代替 Hilt 的依赖注入代码生成 |
| `server` | 本地服务，零依赖单文件 |
| `test` | 本地服务的测试，以及 CI 里对整个镜像的浏览器检查 |

## 与 Android 版的区别

由浏览器决定、无法做到一致的部分：

- **登录与 Cloudflare 验证**：网页读不到其他网站的 Cookie。登录（站点要求勾选「我是人類」，不能直接提交账号密码）或遇到 Cloudflare 验证时，会打开新标签页，按提示把 Cookie 贴回来。
- **邮箱验证**：站点要求验证注册邮箱后才能评论。被拒时会直接弹窗收验证码，通过后自动重发。
- **播放器**：ExoPlayer 与 MPV 都落到浏览器的 `<video>`；MPV 的 Anime4K 超分用 WebGL2 运行同一套着色器，其余 MPV 专属项（插帧、去色带、硬解方式、自定义参数等）保存但不生效。能播什么编码取决于浏览器。
- **画中画**：切走标签页时自动进入，取决于浏览器是否放行；不放行则和 Android 退到后台一样暂停。
- **下载**：默认存浏览器私有空间；在设置里选择目录后写入真实文件夹（仅 Chromium）。下载只在页面打开时进行，关闭后下次打开继续。
- **单标签页**：同一时间只能在一个标签页运行，避免数据互相覆盖。
- 没有桌面小部件、系统壁纸取色、APK 自动安装（检查更新会把安装包下载下来）；锁屏 / 通知按浏览器能力提供。
- 清除浏览器的网站数据会一并清掉历史和下载，请用「设置 → 数据 → 导出数据备份」。
