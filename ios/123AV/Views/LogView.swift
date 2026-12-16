import SwiftUI
import UIKit

/// 运行日志页：查看全部/仅错误、复制、导出分享、清空。
struct LogView: View {
    @ObservedObject private var log = AppLog.shared
    @State private var errorsOnly = false
    @State private var keyword = ""
    @State private var shareURL: URL?
    @State private var showShare = false
    @State private var copied = false

    private var filtered: [AppLog.Entry] {
        log.entries.filter { entry in
            if errorsOnly, entry.level != .error, entry.level != .warn {
                return false
            }
            if !keyword.isEmpty,
               !entry.line.localizedCaseInsensitiveContains(keyword) {
                return false
            }
            return true
        }
    }

    var body: some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                Toggle("仅错误", isOn: $errorsOnly)
                    .toggleStyle(.button)
                TextField("搜索日志", text: $keyword)
                    .textFieldStyle(.roundedBorder)
                    .autocapitalization(.none)
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)

            HStack(spacing: 10) {
                Button(copied ? "已复制" : "复制全部") {
                    UIPasteboard.general.string = log.exportText()
                    copied = true
                }
                .glassButton()
                Button("导出分享") {
                    shareURL = log.exportFileURL()
                    showShare = shareURL != nil
                }
                .glassButton(prominent: true)
                Button("清空", role: .destructive) {
                    log.clear()
                }
                .glassButton()
                Spacer()
                Text("\(filtered.count) 条")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            }
            .padding(.horizontal, 16)

            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 6) {
                        ForEach(filtered) { entry in
                            Text(entry.line)
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(color(for: entry.level))
                                .textSelection(.enabled)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .id(entry.id)
                        }
                    }
                    .padding(16)
                }
                .onAppear {
                    if let last = filtered.last {
                        proxy.scrollTo(last.id, anchor: .bottom)
                    }
                }
            }
        }
        .glassPageBackground()
        .navigationTitle("运行日志")
        .sheet(isPresented: $showShare) {
            if let shareURL = shareURL {
                ShareSheet(items: [shareURL])
            }
        }
    }

    private func color(for level: AppLog.Level) -> Color {
        switch level {
        case .error: return .red
        case .warn: return .orange
        case .info: return .primary
        case .debug: return .secondary
        }
    }
}

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
