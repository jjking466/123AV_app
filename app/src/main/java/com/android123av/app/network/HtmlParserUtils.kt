package com.android123av.app.network

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.select.Elements
import com.android123av.app.models.PaginationInfo
import com.android123av.app.models.SortOption
import org.jsoup.Jsoup

object HtmlParserUtils {
    
    fun selectFirstAvailable(doc: Document, vararg selectors: String): Elements {
        for (selector in selectors) {
            val elements = doc.select(selector)
            if (elements.isNotEmpty()) {
                return elements
            }
        }
        return Elements()
    }
    
    fun <T> parseListItems(
        html: String,
        itemTypeName: String,
        itemMapper: (Element, Int) -> T?
    ): Pair<List<T>, PaginationInfo> {
        val doc = Jsoup.parse(html)
        val itemsList = mutableListOf<T>()
        
        // 新站：类别 a.gchip、制作商 a.mcard、系列 a.srow；旧站 div 结构兜底
        val elements = selectFirstAvailable(
            doc, "a.gchip", "a.mcard", "a.srow", "div.bl-item", "div.box-item", "div.item"
        )
        
        elements.forEachIndexed { index, element ->
            val item = itemMapper(element, index)
            if (item != null) {
                itemsList.add(item)
            }
        }
        
        val paginationInfo = parsePaginationInfo(doc, "", itemTypeName)
        
        return Pair(itemsList, paginationInfo)
    }
    
    fun extractLinkInfo(element: Element): Pair<String, String>? {
        val linkElement = if (element.tagName() == "a") element
            else element.selectFirst("a") ?: return null
        val href = linkElement.attr("href").trim()
        val id = href.substringAfterLast("/").substringBefore("?")
        return Pair(href, id)
    }
    
    fun extractName(element: Element): String {
        var name = element.selectFirst(".gchip__name, .mcard__name, .srow__name")
            ?.text()?.trim() ?: ""

        if (name.isEmpty()) {
            name = element.attr("title").trim()
        }
        
        if (name.isEmpty()) {
            val linkElement = element.selectFirst("a")
            if (linkElement != null) {
                val nameElement = linkElement.selectFirst("div.name")
                if (nameElement != null) {
                    name = nameElement.text().trim()
                }
            }
        }
        
        if (name.isEmpty()) {
            val linkElement = element.selectFirst("a")
            if (linkElement != null) {
                val imgElement = linkElement.selectFirst("img")
                if (imgElement != null) {
                    name = imgElement.attr("alt")?.trim() ?: ""
                }
            }
        }
        
        if (name.isEmpty()) {
            val linkElement = element.selectFirst("a")
            if (linkElement != null) {
                val textElement = linkElement.selectFirst(":not(:has(img))")
                if (textElement != null) {
                    name = textElement.text().trim()
                }
            }
        }
        
        return name
    }
    
    fun extractVideoCount(element: Element): Int {
        val linkElement = element.selectFirst("a")
        val videoCountText = element.selectFirst(".gchip__count, .mcard__meta, .srow__meta")
            ?.text()?.trim()
            ?: linkElement?.selectFirst("div.text-muted")?.text()?.trim()
            ?: element.selectFirst("div.text-muted")?.text()?.trim() ?: "0"
        return Regex("([0-9][0-9,]*)").find(videoCountText)
            ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0
    }
    
    fun extractAvatarUrl(element: Element): String {
        val linkElement = element.selectFirst("a") ?: return ""
        return linkElement.selectFirst("div.avatar img")?.attr("src")?.trim() ?: ""
    }
    
    fun parsePaginationInfo(doc: Document, currentUrl: String = "", defaultTitle: String = "", isActressPage: Boolean = false): PaginationInfo {
        val info = com.android123av.app.network.parsePaginationInfo(doc)
        return if (info.categoryTitle.isEmpty() && defaultTitle.isNotEmpty()) {
            info.copy(categoryTitle = defaultTitle)
        } else {
            info
        }
    }
}
