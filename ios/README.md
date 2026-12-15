# 123AV iOS 版

SwiftUI 原生重写，零第三方依赖，最低 iOS 16。功能与 Android 版核心对齐：
首页栏目（新发布/最近更新/正在观看/未审查/全部）、搜索、其他（导航菜单与
类别/女演员/制作商/系列索引）、详情与分集播放（AVPlayer + 直连解析 m3u8）、
本地收藏、可用性检测。云端登录/收藏接口已变更且带验证码，未做；收藏保存在本机。

## 工程

工程由 [XcodeGen](https://github.com/yonaskolb/XcodeGen) 的 `project.yml` 定义，
不提交 `.xcodeproj`。本地打开：

```bash
brew install xcodegen
cd ios
python3 scripts/generate_icon.py   # 生成 App 图标占位图（不入库）
xcodegen generate
open 123AV.xcodeproj
```

- Bundle ID：`com.jjking466.av123`，显示名 123AV，版本 1.0.0 (1)
- 站点与 CDN 均为 HTTPS，使用默认 ATS，无例外配置；m3u8 与分片请求带
  User-Agent 与 Referer（embed URL），否则返回 403。

## CI 与安装

GitHub Actions 工作流 `build-ios.yml`（手动触发）在 macOS runner 上生成工程、
以 `CODE_SIGNING_ALLOWED=NO` 编译，并把 `.app` 打包为未签名 `123AV.ipa`。

未签名 IPA 不能直接安装，需自签：

- **AltStore / SideStore**：免费 Apple ID 自签，7 天续签一次；
- **开发者账号**：用自己的证书重签或走 TestFlight。

自签时 Bundle ID 可能被改写，属正常现象。
