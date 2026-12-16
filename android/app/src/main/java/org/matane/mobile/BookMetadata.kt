package org.matane.mobile

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.nodes.Document

private val tagSeparator=Regex("""\s*[,，、;；|·/／#\n]+\s*""")
private val labelPrefix=Regex("""^(?:作\s*者|作家|[类類]\s*[型别別]|标签|標籤|题材|題材|分类|分類|漫画类型|原作)\s*[:：]\s*""")
private val noise=Regex("""^(?:null|undefined|unknown|暂无|未知|其他分类|更多|全部|展开|收起|标签|分類|分类|作者|18\s*\+|成人向?|R[- ]?18|NSFW|打标签|19[rR]|[A-Z]|[0-9.]+(?:万|人|分|亿|话|票)?)$""",RegexOption.IGNORE_CASE)

private fun String.cleanedLabel()=trim().replace(labelPrefix,"").trim().takeUnless{noise.matches(it)}.orEmpty()
internal fun tagLabels(value:String?):List<String> = value.orEmpty().split(tagSeparator)
    .map{it.cleanedLabel()}.filter{it.length in 1..24 && !it.contains("://") && !it.contains('<')}
    .map{when(it){"連載中","连载","連載"->"连载中";"已完結","完結","完结"->"已完结";else->it}}
    .distinct().take(16)

internal fun Book.withLabels(creator:String="", tags:Iterable<String> = emptyList()):Book {
    val names=author.cleanedLabel().ifBlank { creator.cleanedLabel() }.removeSuffix(" 著")
    val labels=(tagLabels(category)+tags.flatMap(::tagLabels)).distinct().take(16)
    return copy(author=names,category=labels.joinToString(" · ").ifBlank{null})
}

internal fun JSONObject.valuesFor(vararg names:String):List<String> {
    fun extract(value:Any?):List<String> = when(value) {
        is JSONArray -> (0 until value.length()).flatMap{extract(value.opt(it))}
        is JSONObject -> listOfNotNull(listOf("name","title","tag_name","tagName","style_name","author_name")
            .firstNotNullOfOrNull{(value.opt(it) as? String)?.takeIf(String::isNotBlank)})
        is String -> listOf(value)
        else -> emptyList()
    }
    return names.flatMap{extract(opt(it))}.map{it.cleanedLabel()}.filter(String::isNotBlank).distinct()
}

internal fun Book.withMetadata(obj:JSONObject):Book {
    val by=obj.valuesFor("author","authors","author_name","authorsTagList","artist","artists").joinToString("、")
    val status=when(obj.optString("status")){
        "completed"->"已完结"
        "ongoing"->"连载中"
        else->""
    }
    return copy(author=by.ifBlank{author}).withLabels(tags=obj.valuesFor(
        "genres","genre","tags","cateTagList","styles","theme","themes","type_name","types","category","category_sub","comic_type"
    )+status)
}

// Reuse the detail document already downloaded by the provider. Do not pick up
// recommendations, page navigation, unrelated keywords or the publisher's byline.
internal fun Book.withDocument(doc:Document?):Book {
    if(doc==null)return withLabels()
    val authorSelectors=listOf(
        "meta[property=og:novel:author],meta[property=novel:author]",
        "[itemprop=author] [itemprop=name], [itemprop=author] a, .comic-detail__author a, .detail-list .author a",
        ".csly1z > a[href*=f=2],p.author a[href*=f=2],p.author:matchesOwn(^作者),p.detail-meta:matchesOwn(^作者),h1 ~ p:matchesOwn(^作者),.TopicHeader .nickname,.TopicHeader .author, .detail-author",
        ".comic-detail__author,.book-info .author,.comic-info .author,.detail-info .author,.comic-author,.manga-author,.works-intro-digi .author,.comic-detail__info .author,.author-name"
    )
    fun values(selector:String)=doc.select(selector).map{el->
        el.attr("content").ifBlank{el.text()}.cleanedLabel()
    }.filter{it.isNotBlank() && it.length<=80 && !it.contains("://")}.distinct()
    val by=if(author.isNotBlank())"" else authorSelectors.asSequence().map(::values)
        .firstOrNull{it.isNotEmpty()}?.joinToString("、").orEmpty()
    val labels=values("meta[property=og:novel:category],meta[property=novel:category],[itemprop=genre],"+
        ".works-intro-tags a,.works-intro-tags span,.comic-detail__tags a,.comic-detail__tags span,.comics-detail__tags a,"+
        ".comic-info .tags a,.comic-info .tag,.detail-list a[href*=/list/],.detail-list .genre,.book-info .tag,"+
        ".detail-info .tag,.comic-detail .tag,.manga-info .tag,.manga-info a[href*=/comics-tag],"+
        ".comic-detail__info a[href*=/classify],.detail-main-info-class .info-tag,.site-card__manga-tags a,"+
        ".panel-author-info .tags a,.comicInfo .info a[href*=/mh-list/],.detail-info-tip a[href*=/manga-list-]")
    val specific=when(sourceId){
        "mkzhan-zh-local/zh","mkzhan-zh-local/app" -> values(".text:contains(题材)").flatMap{it.split(" ")}
        "zerobyw-zh-local/zh" -> values("main div.flex-wrap.text-sm > span").drop(1).filterNot{it.contains("：") || it.contains(":")}
        "krmanhua-zh-local/zh" -> values(".book-info .eyebrow")
        "mh1234-zh-local/zh" -> values("p:has(span.mint-tag)").flatMap{it.split(" ")}
        "dongmanla-zh-local/zh" -> values(".detail-meta:matchesOwn(^题材)")
        "curated/kuaikan" -> values(".classifications > span")
        "manben-zh-local/zh" -> doc.select(".comicInfo .info span").map{it.text()}
            .filter{it.replace(" ","").let{s->s.startsWith("类别：") || s.startsWith("类型：")}}
        "curated/tuku" -> values("h1 ~ div a[href*=/comics-tag],a.tag-item[href*=/comics-tag]")
        "gmanhua-zh-local/zh" -> values(".csly1z > a[href^=/manhua-]")
        else -> emptyList()
    }
    return withLabels(by,labels+specific)
}
