import SwiftUI

/// 我的页：可用性检测 + 关于。
struct ProfileView: View {
    @State private var latencyMs: Int?
    @State private var isTesting = false
    @State private var testError: String?

    var body: some View {
        List {
            Section("可用性检测") {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("123AV 主站")
                        Text("https://123av.com/cn")
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    if isTesting {
                        ProgressView()
                    } else if let latencyMs = latencyMs {
                        Text("\(latencyMs)ms")
                            .foregroundColor(latencyMs < 800 ? .green : .orange)
                            .fontWeight(.semibold)
                    } else if testError != nil {
                        Text("连接失败")
                            .foregroundColor(.red)
                    }
                }
                Button(isTesting ? "测试中…" : "开始测试") {
                    Task { await runTest() }
                }
                .disabled(isTesting)
                if let testError = testError {
                    Text(testError)
                        .font(.footnote)
                        .foregroundColor(.red)
                }
            }

            Section("关于") {
                HStack {
                    Text("版本")
                    Spacer()
                    Text("1.0.0")
                        .foregroundColor(.secondary)
                }
                Text("123AV iOS 版（SwiftUI）。本应用与 www.123av.com 及其关联方无任何隶属、合作或授权关系；内容来自第三方站点，收藏仅保存在本机。")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            }
        }
        .navigationTitle("我的")
    }

    private func runTest() async {
        guard !isTesting else { return }
        isTesting = true
        testError = nil
        defer { isTesting = false }
        do {
            latencyMs = try await SiteAPI.shared.measureLatency()
        } catch {
            latencyMs = nil
            testError = (error as? LocalizedError)?.errorDescription ?? "连接失败"
        }
    }
}
