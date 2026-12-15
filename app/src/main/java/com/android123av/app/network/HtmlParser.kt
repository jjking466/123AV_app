package com.android123av.app.network

import com.android123av.app.models.VideoDetails
import com.android123av.app.models.MenuItem
import com.android123av.app.models.MenuSection
import com.android123av.app.models.Actress
import com.android123av.app.models.Genre
import com.android123av.app.models.Series
import com.android123av.app.models.PaginationInfo
import com.android123av.app.models.Studio
import com.android123av.app.utils.ExceptionHandler
import org.jsoup.Jsoup

fun parseVideoDetails(html: String): VideoDetails? {
    require(html.isNotBlank()) { "HTML content cannot be blank" }

    return ExceptionHandler.safeCallOrNull("parseVideoDetails") {
        val doc = Jsoup.parse(html)

        // 新站详情信息：dl.watch__info > div.watch__info-row > dt + dd
        fun infoRow(label: String) = doc.select("div.watch__info-row").firstOrNull {
            it.selectFirst("dt")?.text()?.trim() == label
        }?.selectFirst("dd")

        fun legacy(label: String) = doc.selectFirst("span:contains($label) + span")

        val code = infoRow("代码")?.text()?.trim()
            ?: legacy("代码")?.text() ?: ""

        val releaseDate = infoRow("发布日期")?.text()?.trim()
            ?: legacy("发布日期")?.text() ?: ""

        val duration = infoRow("时长")?.text()?.trim()
            ?: legacy("时长")?.text() ?: ""

        val performerElement = infoRow("演员") ?: infoRow("女演员") ?: legacy("女演员")
        val performer = performerElement?.text()?.trim() ?: ""
        val performerHref = performerElement?.selectFirst("a")?.attr("href") ?: ""

        val genreElements = infoRow("类别")?.select("a.chip")
            ?.ifEmpty { null }
            ?: doc.select("span.genre a")
        val genres = genreElements.map { it.text() }
        val genreHrefs = genreElements.map { it.attr("href") ?: "" }

        val makerElement = infoRow("制作商") ?: infoRow("制作人") ?: legacy("制作人")
        val maker = makerElement?.text()?.trim() ?: ""
        val makerHref = makerElement?.selectFirst("a")?.attr("href") ?: ""

        val tagElements = infoRow("标签")?.select("a.chip")
            ?.ifEmpty { null }
            ?: doc.select("span:contains(标签) + span a")
        val tags = tagElements.map { it.text() }
        val tagHrefs = tagElements.map { it.attr("href") ?: "" }

        val favouriteCount = doc.select("span[ref=counter]").firstOrNull()?.text()?.toIntOrNull() ?: 0

        // 新站数字 ID 在 x-data="save({ type: 'title', id: 123, ... })" 或
        // player(JSON.parse('...'), 123, 'code', ...) 中；旧站为 button.favourite v-scope。
        val realId = Regex("save\\(\\{\\s*type:\\s*'title',\\s*id:\\s*(\\d+)").find(html)
            ?.groupValues?.get(1)
            ?: Regex("player\\(JSON\\.parse\\('.*?'\\),\\s*(\\d+),", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.get(1)
            ?: doc.select("button.favourite").firstOrNull()?.attr("v-scope")?.let { vScope ->
                Regex("Favourite\\('movie',\\s*(\\d+)").find(vScope)?.groupValues?.get(1) ?: ""
            } ?: ""

        VideoDetails(
            code = code,
            releaseDate = releaseDate,
            duration = duration,
            performer = performer,
            performerHref = performerHref,
            maker = maker,
            makerHref = makerHref,
            genres = genres,
            tags = tags,
            genreHrefs = genreHrefs,
            tagHrefs = tagHrefs,
            favouriteCount = favouriteCount,
            realId = realId
        )
    }
}

fun parseNavigationMenu(html: String): List<MenuSection> {
    return ExceptionHandler.safeCall("parseNavigationMenu", emptyList()) {
        val doc = Jsoup.parse(html)
        val menuSections = mutableListOf<MenuSection>()

        // 新站导航：nav.nav > div.nav__item，带下拉的分组标题 href="#"，
        // 子项在 .dropdown__inner a；无下拉的顶层链接单独成组。
        val navItems = doc.select("nav.nav div.nav__item")
        if (navItems.isNotEmpty()) {
            val topLinks = mutableListOf<MenuItem>()
            for (item in navItems) {
                val titleElement = item.selectFirst("> a.nav__link") ?: continue
                val title = titleElement.text().trim()
                val href = titleElement.attr("href").trim()
                val subLinks = item.select(".dropdown__inner a")
                if (subLinks.isNotEmpty()) {
                    val items = subLinks.mapNotNull { subLink ->
                        val itemTitle = subLink.text().trim()
                        val subHref = subLink.attr("href").trim()
                        if (itemTitle.isNotEmpty() && subHref.isNotEmpty() && subHref != "#") {
                            MenuItem(itemTitle, subHref)
                        } else null
                    }
                    if (title.isNotEmpty() && items.isNotEmpty()) {
                        menuSections.add(MenuSection(title, items))
                    }
                } else if (title.isNotEmpty() && href.isNotEmpty() && href != "#") {
                    topLinks.add(MenuItem(title, href))
                }
            }
            if (topLinks.isNotEmpty()) {
                menuSections.add(0, MenuSection("发现", topLinks))
            }
            return@safeCall menuSections
        }

        // 旧站导航兜底
        val navElement = doc.selectFirst("div.col-auto.nav-wrap ul#nav")
            ?: return@safeCall menuSections
        for (menuItem in navElement.select("li.has-child")) {
            val title = menuItem.selectFirst("> a")?.text()?.trim() ?: continue
            val items = menuItem.select("> ul > li > a").mapNotNull { subLink ->
                val itemTitle = subLink.text().trim()
                val href = subLink.attr("href").trim()
                if (itemTitle.isNotEmpty() && href.isNotEmpty()) MenuItem(itemTitle, href) else null
            }
            if (title.isNotEmpty() && items.isNotEmpty() &&
                !title.contains("更多站点", ignoreCase = true)
            ) {
                menuSections.add(MenuSection(title, items))
            }
        }
        menuSections
    }
}

fun parseActressesFromHtml(html: String): Pair<List<Actress>, PaginationInfo> {
    return ExceptionHandler.safeCall("parseActressesFromHtml", Pair(emptyList(), PaginationInfo(1, 1, false, false))) {
        val doc = Jsoup.parse(html)
        val actresses = mutableListOf<Actress>()

        // 新站：div.actress，名字 a.actress__name，头像 a.actress__avatar 的
        // background-image，视频数在 a.actress__meta 文本中；旧站 div.box-item 兜底。
        val actressElements = doc.select("div.actress").ifEmpty { doc.select("div.box-item") }

        actressElements.forEach { element ->
            val nameElement = element.selectFirst("a.actress__name")
            val linkElement = nameElement ?: element.selectFirst("a") ?: return@forEach
            val href = linkElement.attr("href").trim()
            val id = href.substringAfterLast("/").substringBefore("?")
            val name = nameElement?.text()?.trim()
                ?: linkElement.selectFirst("div.name")?.text()?.trim() ?: ""

            val avatarStyle = element.selectFirst("a.actress__avatar")?.attr("style") ?: ""
            val avatarUrl = Regex("url\\('?([^')]+)'?\\)").find(avatarStyle)
                ?.groupValues?.get(1)
                ?: HtmlParserUtils.extractAvatarUrl(element)

            val metaText = element.selectFirst("a.actress__meta")?.text()
                ?: linkElement.selectFirst("div.detail div.text-muted")?.text() ?: ""
            val videoCount = Regex("([0-9][0-9,]*)").find(metaText)
                ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0

            if (name.isNotEmpty() && id.isNotEmpty()) {
                actresses.add(Actress(id, name, avatarUrl, videoCount))
            }
        }

        val paginationInfo = HtmlParserUtils.parsePaginationInfo(doc, "", "热门女演员", true)

        Pair(actresses, paginationInfo)
    }
}




fun parseGenresFromHtml(html: String, currentUrl: String = ""): Pair<List<Genre>, PaginationInfo> {
    return ExceptionHandler.safeCall("parseGenresFromHtml", Pair(emptyList(), PaginationInfo(1, 1, false, false))) {
        val (genresList, paginationInfo) = HtmlParserUtils.parseListItems(html, "类型") { element, index ->
            val linkInfo = HtmlParserUtils.extractLinkInfo(element)
            if (linkInfo != null) {
                val (_, id) = linkInfo
                val name = HtmlParserUtils.extractName(element)
                val videoCount = HtmlParserUtils.extractVideoCount(element)
                
                if (name.isNotEmpty()) {
                    val finalId = id.ifEmpty { "genre_${System.currentTimeMillis()}_$index" }
                    Genre(finalId, name, videoCount)
                } else {
                    null
                }
            } else {
                null
            }
        }
        
        Pair(genresList, paginationInfo)
    }
}




fun parseStudiosFromHtml(html: String, currentUrl: String = ""): Pair<List<Studio>, PaginationInfo> {
    return ExceptionHandler.safeCall("parseStudiosFromHtml", Pair(emptyList(), PaginationInfo(1, 1, false, false))) {
        val (studiosList, paginationInfo) = HtmlParserUtils.parseListItems(html, "制作人") { element, index ->
            val linkInfo = HtmlParserUtils.extractLinkInfo(element)
            if (linkInfo != null) {
                val (_, id) = linkInfo
                val name = HtmlParserUtils.extractName(element)
                val videoCount = HtmlParserUtils.extractVideoCount(element)
                
                if (name.isNotEmpty()) {
                    val finalId = id.ifEmpty { "studio_${System.currentTimeMillis()}_$index" }
                    Studio(finalId, name, videoCount)
                } else {
                    null
                }
            } else {
                null
            }
        }
        
        Pair(studiosList, paginationInfo)
    }
}




fun parseSeriesFromHtml(html: String, currentUrl: String = ""): Pair<List<Series>, PaginationInfo> {
    return ExceptionHandler.safeCall("parseSeriesFromHtml", Pair(emptyList(), PaginationInfo(1, 1, false, false))) {
        val (seriesList, paginationInfo) = HtmlParserUtils.parseListItems(html, "系列") { element, _ ->
            val linkInfo = HtmlParserUtils.extractLinkInfo(element)
            if (linkInfo != null) {
                val (_, id) = linkInfo
                val name = HtmlParserUtils.extractName(element)
                val videoCount = HtmlParserUtils.extractVideoCount(element)
                
                if (name.isNotEmpty() && id.isNotEmpty()) {
                    Series(id, name, videoCount)
                } else {
                    null
                }
            } else {
                null
            }
        }
        
        Pair(seriesList, paginationInfo)
    }
}



