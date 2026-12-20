package com.nova.toolbox.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.toolbox.ui.theme.Butter
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamMuted
import com.nova.toolbox.ui.theme.Lilac
import com.nova.toolbox.ui.theme.LilacDeep
import com.nova.toolbox.ui.theme.Mist
import com.nova.toolbox.ui.theme.MistDeep
import com.nova.toolbox.ui.theme.Peach
import com.nova.toolbox.ui.theme.Rose
import com.nova.toolbox.ui.theme.RoseDeep
import com.nova.toolbox.ui.theme.Sage
import com.nova.toolbox.ui.theme.SageDeep

/**
 * Region detection for node avatars. Flags are bundled PNG drawables
 * (res/drawable-nodpi/flag_<iso>.png, rendered from the public-domain
 * hampusborgos/country-flags SVG set).
 */
object RegionFlags {
    private val keywords: List<Pair<String, String>> = buildList {
        fun add(code: String, vararg words: String) {
            for (w in words) add(w.lowercase() to code)
        }
        add("tw", "台湾", "台北", "台中", "高雄", "新北", "桃园", "新竹", "彰化", "嘉义", "台南", "花莲", "台东", "宜兰", "基隆", "屏东", "云林", "南投", "台湾省", "taiwan", "taipei", "taiwan")
        add("hk", "香港", "港岛", "九龙", "新界", "沙田", "荃湾", "铜锣湾", "中环", "旺角", "将军澳", "hong kong", "hongkong")
        add("mo", "澳门", "澳門", "macau", "macao")
        add("jp", "日本", "东京", "大阪", "名古屋", "埼玉", "横滨", "福冈", "札幌", "神户", "京都", "冲绳", "japan", "tokyo", "osaka")
        add("kr", "韩国", "韓國", "首尔", "首爾", "春川", "釜山", "仁川", "大邱", "大田", "光州", "korea", "seoul")
        add("sg", "新加坡", "狮城", "獅城", "singapore")
        add("us", "美国", "美國", "洛杉矶", "圣何塞", "硅谷", "西雅图", "纽约", "达拉斯", "芝加哥", "凤凰城", "华盛顿", "波特兰", "亚特兰大", "迈阿密", "休斯顿", "圣路易斯", "拉斯维加斯", "圣克拉拉", "美西", "美东", "usa", "united states", "america", "los angeles", "san jose", "seattle", "new york", "dallas", "chicago")
        add("ca", "加拿大", "多伦多", "温哥华", "蒙特利尔", "卡尔加里", "渥太华", "canada", "toronto", "vancouver")
        add("gb", "英国", "英國", "伦敦", "曼彻斯特", "爱丁堡", "伯明翰", "united kingdom", "england", "london")
        add("de", "德国", "德國", "法兰克福", "柏林", "慕尼黑", "纽伦堡", "杜塞尔多夫", "germany", "frankfurt", "berlin", "munich")
        add("fr", "法国", "法國", "巴黎", "马赛", "里昂", "france", "paris")
        add("nl", "荷兰", "荷蘭", "阿姆斯特丹", "鹿特丹", "netherlands", "amsterdam")
        add("tr", "土耳其", "伊斯坦布尔", "安卡拉", "turkey", "turkiye", "istanbul")
        add("in", "印度", "孟买", "新德里", "班加罗尔", "india", "mumbai", "delhi")
        add("vn", "越南", "胡志明", "河内", "岘港", "vietnam", "hanoi")
        add("ph", "菲律宾", "菲律賓", "马尼拉", "宿务", "philippines", "manila")
        add("th", "泰国", "泰國", "曼谷", "清迈", "thailand", "bangkok")
        add("my", "马来西亚", "馬來西亞", "吉隆坡", "新山", "malaysia", "kuala lumpur")
        add("au", "澳大利亚", "澳洲", "悉尼", "墨尔本", "布里斯班", "珀斯", "阿德莱德", "australia", "sydney", "melbourne")
        add("ru", "俄罗斯", "俄羅斯", "莫斯科", "圣彼得堡", "新西伯利亚", "russia", "moscow")
        add("it", "意大利", "義大利", "米兰", "罗马", "都灵", "italy", "milan", "rome")
        add("es", "西班牙", "马德里", "巴塞罗那", "spain", "madrid", "barcelona")
        add("ch", "瑞士", "苏黎世", "日内瓦", "switzerland", "zurich", "geneva")
        add("se", "瑞典", "斯德哥尔摩", "sweden", "stockholm")
        add("fi", "芬兰", "赫尔辛基", "finland", "helsinki")
        add("no", "挪威", "奥斯陆", "norway", "oslo")
        add("dk", "丹麦", "哥本哈根", "denmark", "copenhagen")
        add("pl", "波兰", "华沙", "poland", "warsaw")
        add("ie", "爱尔兰", "都柏林", "ireland", "dublin")
        add("pt", "葡萄牙", "里斯本", "波尔图", "portugal", "lisbon")
        add("at", "奥地利", "维也纳", "austria", "vienna")
        add("be", "比利时", "布鲁塞尔", "belgium", "brussels")
        add("cz", "捷克", "布拉格", "czech", "prague")
        add("ro", "罗马尼亚", "布加勒斯特", "romania", "bucharest")
        add("hu", "匈牙利", "布达佩斯", "hungary", "budapest")
        add("gr", "希腊", "雅典", "greece", "athens")
        add("ua", "乌克兰", "基辅", "ukraine", "kyiv")
        add("rs", "塞尔维亚", "贝尔格莱德", "serbia", "belgrade")
        add("il", "以色列", "特拉维夫", "israel", "tel aviv")
        add("ae", "阿联酋", "迪拜", "阿布扎比", "uae", "emirates", "dubai")
        add("sa", "沙特", "利雅得", "saudi", "riyadh")
        add("qa", "卡塔尔", "多哈", "qatar", "doha")
        add("kw", "科威特", "kuwait")
        add("kz", "哈萨克斯坦", "阿拉木图", "kazakhstan", "almaty")
        add("pk", "巴基斯坦", "卡拉奇", "islamabad", "pakistan")
        add("bd", "孟加拉", "达卡", "bangladesh", "dhaka")
        add("lk", "斯里兰卡", "科伦坡", "sri lanka")
        add("np", "尼泊尔", "加德满都", "nepal")
        add("mm", "缅甸", "仰光", "myanmar", "yangon")
        add("kh", "柬埔寨", "金边", "cambodia", "phnom penh")
        add("la", "老挝", "万象", "laos")
        add("mn", "蒙古", "ulaanbaatar", "mongolia")
        add("id", "印度尼西亚", "印尼", "雅加达", "巴厘岛", "indonesia", "jakarta")
        add("bn", "文莱", "brunei")
        add("nz", "新西兰", "奥克兰", "惠灵顿", "new zealand", "auckland")
        add("br", "巴西", "圣保罗", "里约", "brazil", "sao paulo")
        add("ar", "阿根廷", "布宜诺斯艾利斯", "argentina")
        add("cl", "智利", "圣地亚哥", "chile")
        add("mx", "墨西哥", "墨西哥城", "mexico")
        add("pe", "秘鲁", "利马", "peru")
        add("co", "哥伦比亚", "波哥大", "colombia")
        add("za", "南非", "约翰内斯堡", "开普敦", "south africa")
        add("eg", "埃及", "开罗", "egypt", "cairo")
        add("ng", "尼日利亚", "拉各斯", "nigeria")
        add("ke", "肯尼亚", "内罗毕", "kenya")
        add("ma", "摩洛哥", "卡萨布兰卡", "morocco")
        add("ir", "伊朗", "德黑兰", "iran", "tehran")
        add("iq", "伊拉克", "巴格达", "iraq")
        add("ge", "格鲁吉亚", "第比利斯", "georgia", "tbilisi")
        add("am", "亚美尼亚", "埃里温", "armenia")
        add("az", "阿塞拜疆", "巴库", "azerbaijan")
        add("by", "白俄罗斯", "明斯克", "belarus")
        add("md", "摩尔多瓦", "基希讷乌", "moldova")
        add("al", "阿尔巴尼亚", "地拉那", "albania")
        add("cn", "中国大陆", "回国", "国内", "上海", "北京", "广州", "深圳", "杭州", "成都", "重庆", "南京", "武汉", "西安", "天津", "苏州", "青岛", "厦门", "福州", "长沙", "郑州", "济南", "合肥", "昆明", "大连", "沈阳", "哈尔滨", "宁波", "无锡", "佛山", "东莞", "珠海", "三亚", "海口", "贵阳", "南宁", "兰州", "太原", "石家庄", "乌鲁木齐", "呼和浩特", "银川", "西宁", "拉萨", "南昌", "长春")
        // short ISO codes, matched only as separate tokens
        add("jp", "jp", "jpn"); add("kr", "kr", "kor"); add("tw", "tw", "twn"); add("hk", "hk", "hkg", "hk01", "hkbn")
        add("mo", "mo"); add("sg", "sg", "sgp"); add("us", "us", "usa"); add("ca", "ca"); add("gb", "uk", "gb", "gbr")
        add("de", "de", "deu"); add("fr", "fr", "fra"); add("nl", "nl", "nld"); add("tr", "tr", "tur"); add("in", "in", "ind")
        add("vn", "vn", "vnm"); add("ph", "ph", "phl"); add("th", "th", "tha"); add("my", "my", "mys"); add("au", "au", "aus")
        add("ru", "ru", "rus"); add("it", "it", "ita"); add("es", "es", "esp"); add("ch", "ch", "che"); add("se", "se", "swe")
        add("fi", "fi", "fin"); add("no", "no", "nor"); add("dk", "dk", "dnk"); add("pl", "pl", "pol"); add("ie", "ie", "irl")
        add("pt", "pt", "prt"); add("at", "at", "aut"); add("be", "be", "bel"); add("cz", "cz", "cze"); add("ro", "ro", "rou")
        add("hu", "hu", "hun"); add("gr", "gr", "grc"); add("ua", "ua", "ukr"); add("rs", "rs", "srb"); add("il", "il", "isr")
        add("ae", "ae", "are"); add("sa", "sa", "sau"); add("qa", "qa", "qat"); add("kw", "kw", "kwt"); add("kz", "kz", "kaz")
        add("pk", "pk", "pak"); add("bd", "bd", "bgd"); add("lk", "lk", "lka"); add("np", "np", "npl"); add("mm", "mm", "mmr")
        add("kh", "kh", "khm"); add("la", "la", "lao"); add("mn", "mn", "mng"); add("id", "id", "idn"); add("bn", "bn", "brn")
        add("nz", "nz", "nzl"); add("br", "br", "bra"); add("ar", "ar", "arg"); add("cl", "cl", "chl"); add("mx", "mx", "mex")
        add("pe", "pe", "per"); add("co", "co", "col"); add("za", "za", "zaf"); add("eg", "eg", "egy"); add("ng", "ng", "nga")
        add("ke", "ke", "ken"); add("ma", "ma", "mar"); add("ir", "ir", "irn"); add("iq", "iq", "irq"); add("ge", "ge", "geo")
        add("am", "am", "arm"); add("az", "az", "aze"); add("by", "by", "blr"); add("md", "md", "mda"); add("al", "al", "alb")
        add("cn", "cn", "chn")
    }.sortedByDescending { it.first.length }

    private val phraseEntries = keywords.filter { it.first.any { ch -> ch.code > 127 } || it.first.length > 3 }
    // Short latin codes are only trusted when they are unambiguous tokens
    // (avoids e.g. "no" in "No.1" or "in" in ordinary English names).
    private val TOKEN_STOPWORDS = setOf(
        "in", "it", "id", "my", "no", "la", "at", "be", "co", "am", "ma", "pe",
        "by", "al", "ge", "md", "ng", "ke", "eg", "cl", "ar", "ie", "ro", "rs",
        "sa", "qa", "kw", "is", "to", "or", "do", "on", "an", "as", "if", "of", "gb",
    )
    private val tokenEntries = keywords
        .filter { entry -> entry.first.all { it.code < 128 } && entry.first.length <= 3 && entry.first !in TOKEN_STOPWORDS }
        .map { it.second to Regex("(?<![A-Za-z])" + Regex.escape(it.first.uppercase()) + "(?![A-Za-z])") }

    fun fromEmoji(text: String): String? {
        val chars = text.codePoints().toArray()
        for (i in 0 until chars.size - 1) {
            val a = chars[i]
            val b = chars[i + 1]
            if (a in 0x1F1E6..0x1F1FF && b in 0x1F1E6..0x1F1FF) {
                return "" + ('a' + (a - 0x1F1E6)) + ('a' + (b - 0x1F1E6))
            }
        }
        return null
    }

    /** Returns a lowercase ISO code such as "jp", "us", "hk" or null when unknown. */
    fun detect(text: String): String? {
        if (text.isBlank()) return null
        fromEmoji(text)?.let { return it }
        val lower = text.lowercase()
        for ((word, code) in phraseEntries) {
            if (lower.contains(word)) return code
        }
        for ((code, regex) in tokenEntries) {
            // Case-sensitive uppercase tokens only: avoids matching "us" inside an
            // email address, "us" in ordinary words, or "GB" data-size suffixes.
            if (regex.containsMatchIn(text)) return code
        }
        return null
    }
}

@Composable
private fun fallbackPalette(seed: String): Pair<Color, Color> {
    val list = listOf(
        Peach to CaramelDeep,
        Butter to CaramelDeep,
        Sage to SageDeep,
        Mist to MistDeep,
        Lilac to LilacDeep,
        Rose to RoseDeep,
    )
    return list[(seed.hashCode() and 0x7fffffff) % list.size]
}

/**
 * Node avatar: a crisp rounded flag when the node name mentions a country/region,
 * otherwise a pastel circle with the node's first character.
 */
@Composable
fun NodeAvatar(
    name: String,
    seed: String = name,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
) {
    val context = LocalContext.current
    val code = remember(name) { RegionFlags.detect(name) }
    if (code != null) {
        val resId = remember(code) { context.resources.getIdentifier("flag_$code", "drawable", context.packageName) }
        if (resId != 0) {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CreamMuted),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(resId),
                    contentDescription = "地区旗帜 $code",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.32f)
                        .clip(RoundedCornerShape(6.dp)),
                )
            }
            return
        }
    }
    val (background, content) = fallbackPalette(seed)
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "N"
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleMedium,
            color = content,
            fontWeight = FontWeight.Bold,
        )
    }
}
