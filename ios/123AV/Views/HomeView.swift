import SwiftUI

/// 首页：栏目切换 + 视频网格。
struct HomeView: View {
    private struct Channel: Identifiable {
        var title: String
        var path: String
        var id: String { path }
    }

    private let channels: [Channel] = [
        Channel(title: "新发布", path: "new"),
        Channel(title: "最近更新", path: "recent"),
        Channel(title: "正在观看", path: "hot"),
        Channel(title: "未审查", path: "uncensored"),
        Channel(title: "全部", path: "all")
    ]

    @State private var selectedPath = "new"

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                GlassGroup(spacing: 16) {
                    HStack(spacing: 10) {
                        ForEach(channels) { channel in
                            Button(channel.title) {
                                selectedPath = channel.path
                            }
                            .font(.subheadline)
                            .fontWeight(selectedPath == channel.path ? .semibold : .regular)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 9)
                            .foregroundColor(selectedPath == channel.path ? .white : .primary)
                            .glassCapsule(
                                tint: selectedPath == channel.path ? Color.accentColor : nil,
                                interactive: true
                            )
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                }
            }

            // 切换栏目时重建列表（新的 ViewModel）。
            VideoGridView(path: selectedPath)
                .id(selectedPath)
        }
        .glassPageBackground()
        .navigationTitle("123AV")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                NavigationLink(destination: SearchView()) {
                    Image(systemName: "magnifyingglass")
                }
                .accessibilityLabel("搜索")
            }
        }
    }
}

/// 搜索页：输入关键词提交后分页展示结果。
struct SearchView: View {
    @State private var query = ""
    @State private var submittedQuery = ""

    var body: some View {
        Group {
            if submittedQuery.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 40))
                        .foregroundColor(.secondary)
                    Text("输入关键词开始搜索")
                        .foregroundColor(.secondary)
                }
                .padding(32)
                .glassCard(cornerRadius: 28)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                VideoGridView(path: searchPath(for: submittedQuery))
                    .id(submittedQuery)
            }
        }
        .glassPageBackground()
        .navigationTitle("搜索")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, prompt: "搜索视频")
        .onSubmit(of: .search) {
            submittedQuery = query.trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }

    private func searchPath(for keyword: String) -> String {
        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&=+")
        let encoded = keyword.addingPercentEncoding(withAllowedCharacters: allowed) ?? keyword
        return "search?keyword=\(encoded)"
    }
}
