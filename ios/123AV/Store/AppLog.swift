import Foundation
import UIKit

/// 全局运行日志：网络请求/连接检测/列表解析/WebView 提取/播放/异常
/// 全部记录，持久化到 Documents/app-log.txt（2MB 轮转），
/// 我的页可查看/复制/导出分享/清空，方便真机排查「连接失败」等错误。
final class AppLog: ObservableObject {
    static let shared = AppLog()

    enum Level: String {
        case debug = "DEBUG"
        case info = "INFO"
        case warn = "WARN"
        case error = "ERROR"
    }

    struct Entry: Identifiable {
        let id = UUID()
        let date: Date
        let level: Level
        let category: String
        let message: String

        var line: String {
            "\(AppLog.timeFormatter.string(from: date)) [\(level.rawValue)] [\(category)] \(message)"
        }
    }

    @Published private(set) var entries: [Entry] = []

    private let queue = DispatchQueue(label: "app.log", qos: .utility)
    private let maxEntries = 1000
    private let maxFileBytes = 2 * 1024 * 1024

    static let timeFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateFormat = "MM-dd HH:mm:ss.SSS"
        return formatter
    }()

    var fileURL: URL {
        let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        return dir.appendingPathComponent("app-log.txt")
    }

    private init() {
        rotateIfNeeded()
        loadTail()
        installCrashHandler()
        log(.info, "App", "启动 \(Self.environmentSummary())")
    }

    static func environmentSummary() -> String {
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "?"
        let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "?"
        let device = UIDevice.current
        return "v\(version) build \(build) | \(device.model) iOS \(device.systemVersion)"
    }

    // MARK: - 记录

    func log(_ level: Level, _ category: String, _ message: String) {
        let entry = Entry(date: Date(), level: level, category: category, message: message)
        queue.async { [weak self] in
            self?.appendToFile(entry.line)
        }
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.entries.append(entry)
            if self.entries.count > self.maxEntries {
                self.entries.removeFirst(self.entries.count - self.maxEntries)
            }
        }
        #if DEBUG
        print(entry.line)
        #endif
    }

    static func debug(_ category: String, _ message: String) {
        shared.log(.debug, category, message)
    }

    static func info(_ category: String, _ message: String) {
        shared.log(.info, category, message)
    }

    static func warn(_ category: String, _ message: String) {
        shared.log(.warn, category, message)
    }

    static func error(_ category: String, _ message: String) {
        shared.log(.error, category, message)
    }

    /// 记录 NSError 全量信息（域/错误码/描述），连接失败排查核心。
    static func error(_ category: String, _ context: String, _ error: Error) {
        let ns = error as NSError
        shared.log(.error, category,
                   "\(context) 失败 domain=\(ns.domain) code=\(ns.code) \(ns.localizedDescription) | \(NetDiag.explain(ns))")
    }

    // MARK: - 查看/导出/清空

    func exportText() -> String {
        var header = "123AV iOS 运行日志\n\(Self.environmentSummary())\n"
        header += "导出时间 \(Self.timeFormatter.string(from: Date()))\n"
        header += "----------------------------------------\n"
        if let fileText = try? String(contentsOf: fileURL, encoding: .utf8),
           !fileText.isEmpty {
            return header + fileText
        }
        return header + entries.map(\.line).joined(separator: "\n")
    }

    /// 导出为临时文件供系统分享（文件 App/微信/AirDrop）。
    func exportFileURL() -> URL? {
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("123AV-log.txt")
        do {
            try exportText().write(to: url, atomically: true, encoding: .utf8)
            return url
        } catch {
            log(.error, "Log", "导出日志失败 \(error.localizedDescription)")
            return nil
        }
    }

    func clear() {
        queue.async { [weak self] in
            guard let self = self else { return }
            try? FileManager.default.removeItem(at: self.fileURL)
        }
        DispatchQueue.main.async { [weak self] in self?.entries = [] }
        log(.info, "App", "日志已清空 \(Self.environmentSummary())")
    }

    var errorCount: Int {
        entries.filter { $0.level == .error || $0.level == .warn }.count
    }

    // MARK: - 持久化

    private func appendToFile(_ line: String) {
        let data = Data((line + "\n").utf8)
        if let handle = try? FileHandle(forWritingTo: fileURL) {
            defer { try? handle.close() }
            _ = try? handle.seekToEnd()
            try? handle.write(contentsOf: data)
        } else {
            try? data.write(to: fileURL)
        }
    }

    private func rotateIfNeeded() {
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: fileURL.path),
              let size = attrs[.size] as? Int, size > maxFileBytes,
              let text = try? String(contentsOf: fileURL, encoding: .utf8) else { return }
        let tail = String(text.suffix(maxFileBytes / 2))
        try? tail.write(to: fileURL, atomically: true, encoding: .utf8)
    }

    private func loadTail() {
        guard let text = try? String(contentsOf: fileURL, encoding: .utf8) else { return }
        let lines = text.split(separator: "\n").suffix(300)
        entries = lines.map {
            Entry(date: Date(), level: .info, category: "历史", message: String($0))
        }
    }

    private func installCrashHandler() {
        // NSSetUncaughtExceptionHandler 需要 C 函数指针，闭包不能捕获上下文，
        // 故传全局函数，日志路径在函数内现算。
        NSSetUncaughtExceptionHandler(appLogUncaughtExceptionHandler)
    }
}

/// 未捕获异常处理（全局函数，不捕获任何上下文，可作 C 函数指针）。
private func appLogUncaughtExceptionHandler(_ exception: NSException) {
    let text = "[CRASH] \(exception.name.rawValue) \(exception.reason ?? "")\n"
        + exception.callStackSymbols.joined(separator: "\n") + "\n"
    guard let dir = FileManager.default.urls(for: .documentDirectory,
                                             in: .userDomainMask).first else { return }
    let path = dir.appendingPathComponent("app-log.txt").path
    if let handle = FileHandle(forWritingAtPath: path) {
        handle.seekToEndOfFile()
        handle.write(Data(text.utf8))
        handle.closeFile()
    } else {
        try? Data(text.utf8).write(to: URL(fileURLWithPath: path))
    }
}
