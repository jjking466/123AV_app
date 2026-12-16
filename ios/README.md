# 123AV iOS 版

SwiftUI 原生重写，零第三方依赖，最低 iOS 16，iOS 26 Liquid Glass +
低版本毛玻璃回退。功能与 Android v1.1.4 同步：34 站点（123AV/MissAV +
32 外部站，MelonsTube 已删除）站点切换（置顶/隐藏）、分类按原站、
详情多播放源选择（JavGuru/Coser/MJV vfcz 两档/JAV777/91Porna 等）、
播放失败自动换源/跨源、备用地址轮换、自定义背景（图片/流动颜色）+
玻璃模糊调节、离线账号 + 本地收藏（按账号隔离）、沉浸式全屏、
模糊封面加载页、开屏海报墙、搜索历史、可用性检测。直连站 URLSession
解析，需过验证的站用隐藏 WKWebView 提取，失败回退网页版。

## 工程

工程由 [XcodeGen](https://github.com/yonaskolb/XcodeGen) 的 `project.yml` 定义，
不提交 `.xcodeproj`。本地打开：

```bash
brew install xcodegen
cd ios
python3 scripts/generate_icon.py   # 生成 App 图标（粉色女仆播放键，base64 内嵌脚本）
xcodegen generate
open 123AV.xcodeproj
```

- Bundle ID：`com.jjking466.av123`，显示名 123AV，版本 1.1.4 (2)
- 站点与 CDN 均为 HTTPS，使用默认 ATS，无例外配置；m3u8 与分片请求带
  User-Agent 与 Referer（embed URL），否则返回 403。

## CI 与安装

GitHub Actions 工作流 `build-ios.yml`（手动触发）在 macOS runner 上生成工程、
以 `CODE_SIGNING_ALLOWED=NO` 编译，并把 `.app` 打包为未签名 `123AV.ipa`。

未签名 IPA 不能直接安装，需自签：

- **AltStore / SideStore**：免费 Apple ID 自签，7 天续签一次；
- **开发者账号**：用自己的证书重签或走 TestFlight。

自签时 Bundle ID 可能被改写，属正常现象。
