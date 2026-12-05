package my.noveldokusha.core.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** Batch import validates everything before the caller changes preferences. */
object RegexRuleBatch {
    private val json = Json { ignoreUnknownKeys = true }
    private val colorPattern = Regex("#[0-9a-fA-F]{6}")
    fun validColor(value: String): Boolean = value.isEmpty() || colorPattern.matches(value)

    private fun validate(rules: List<RegexRule>): List<RegexRule> {
        require(rules.isNotEmpty()) { "No rules found" }
        require(rules.size <= 2000) { "At most 2000 rules per import" }
        rules.forEachIndexed { index, rule ->
            require(rule.pattern.isNotBlank() && rule.pattern.length <= 16384) { "Rule ${index + 1}: invalid pattern length" }
            require(rule.replacement.length <= 16384) { "Rule ${index + 1}: replacement too long" }
            require(validColor(rule.foregroundColor)) { "Rule ${index + 1}: use #RRGGBB" }
            try { Regex(rule.effectivePattern) } catch (e: Exception) {
                throw IllegalArgumentException("Rule ${index + 1}: invalid regex", e)
            }
        }
        return rules
    }

    fun grouped(rules: List<RegexRule>, id: String, name: String): List<RegexRule> {
        require(id.isNotBlank())
        return rules.map { it.copy(batchId = id, batchName = name) }
    }

    fun setGroupEnabled(rules: List<RegexRule>, id: String, enabled: Boolean): List<RegexRule> {
        require(id.isNotBlank())
        return rules.map { if (it.groupId == id) it.copy(isEnabled = enabled) else it }
    }

    fun deleteGroup(rules: List<RegexRule>, id: String): List<RegexRule> {
        require(id.isNotBlank())
        return rules.filterNot { it.groupId == id }
    }

    fun merge(existing: List<RegexRule>, imported: List<RegexRule>): List<RegexRule> {
        val valid = validate(imported)
        val seen = existing.mapTo(mutableSetOf()) { it.pattern }
        return existing + valid.filter { seen.add(it.pattern) }
    }

    fun parse(input: String): List<RegexRule> {
        require(input.length <= 2_000_000) { "Import is too large" }
        val trimmed = input.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (trimmed.startsWith("{") || (trimmed.startsWith("[") &&
            trimmed.drop(1).trimStart().let { it.startsWith("{") || it.startsWith("]") })) {
            val root = json.parseToJsonElement(trimmed)
            val array = when (root) {
                is JsonArray -> root
                is JsonObject -> root["USER_REGEX_CLEANUP_RULES"] as? JsonArray
                else -> null
            } ?: throw IllegalArgumentException("Expected a JSON rule array")
            return validate(json.decodeFromJsonElement<List<RegexRule>>(array))
        }

        val rules = mutableListOf<RegexRule>()
        val lines = trimmed.lines()
        if (lines.any { it.startsWith("Pattern:") }) {
            var pending: String? = null
            lines.forEachIndexed { index, line ->
                when {
                    line.startsWith("Pattern:") -> {
                        require(pending == null) { "Line ${index + 1}: missing Replacement" }
                        pending = line.removePrefix("Pattern:").removePrefix(" ")
                    }
                    line.startsWith("Replacement:") -> {
                        val pattern = requireNotNull(pending) { "Line ${index + 1}: missing Pattern" }
                        rules += RegexRule(pattern, line.removePrefix("Replacement:").removePrefix(" "))
                        pending = null
                    }
                    pending != null && line.isNotBlank() ->
                        throw IllegalArgumentException("Line ${index + 1}: expected Replacement")
                }
            }
            require(pending == null) { "Missing final Replacement" }
        } else {
            lines.forEachIndexed { index, line ->
                if (line.isNotBlank()) {
                    val tab = line.indexOf('\t')
                    require(tab > 0) { "Line ${index + 1}: expected pattern<TAB>replacement" }
                    rules += RegexRule(line.substring(0, tab), line.substring(tab + 1))
                }
            }
        }
        return validate(rules)
    }

    private fun pairs(raw: String): List<Pair<String, String>> =
        raw.trim().split(Regex("\\s+")).chunked(2).map { it[0] to it[1] }.sortedBy { it.first }

    /** Conservative, case-sensitive Pinyin allowlist; ambiguous words require an adjacent anchor. */
    fun turkishPinyin(): List<RegexRule> {
        val left = "(?<![\\p{L}\\p{M}\\p{N}_])"
        val right = "(?![\\p{L}\\p{M}\\p{N}_])"
        val sep = "[ \\t\\u00A0]+"
        val anchor = "(?:Xiao|Xian|Xiang|Xiong|Xuan|Xue|Zhang|Zheng|Zhong|Zhuang|Qing|Qiang|Qiong|Qiao|Jiang|Jiong|Chuang|Shuang|Huang)"
        return buildList {
            pairs(ambiguous).forEach { (source, target) ->
                add(RegexRule(left + source + right + "(?=" + sep + anchor + right + ")", target, description = "[TR-PINYIN v1] " + source))
                add(RegexRule(left + "(" + anchor + sep + ")" + source + right, "$1" + target, description = "[TR-PINYIN v1] " + source))
            }
            pairs(standalone).forEach { (source, target) ->
                add(RegexRule(left + source + right, target, description = "[TR-PINYIN v1] " + source))
            }
        }
    }

    private const val standalone = "Xiao Şyao Xian Şyen Xia Şya Xie Şye Xin Şin Xing Şing Xiong Şyong Xiu Şyou Xuan Şüen Xue Şüe Xun Şün Xiang Şyang Qia Çya Qian Çyen Qiang Çyang Qiao Çyao Qie Çye Qin Çin Qing Çing Qiong Çyong Qiu Çyou Quan Çüen Que Çüe Qun Çün Wai Vay Wan Van Wang Vang Wei Vey Wen Vın Weng Vıng Zha Ca Zhai Cay Zhan Can Zhang Cang Zhao Cao Zhe Cı Zhen Cın Zheng Cıng Zhi Cı Zhong Cong Zhou Cou Zhu Cu Zhua Cua Zhuai Cuay Zhuan Cuan Zhuang Cuang Zhui Cuey Zhun Cun Zhuo Cuo Chang Çang Chao Çao Chen Çın Cheng Çıng Chong Çong Chou Çou Chu Çu Chua Çua Chuai Çuay Chuan Çuan Chuang Çuang Chui Çuey Chun Çun Chuo Çuo Shai Şay Shang Şang Shao Şao Shen Şın Sheng Şıng Shou Şou Shua Şua Shuai Şuay Shuan Şuan Shuang Şuang Shui Şuey Shuo Şuo Jia Cya Jian Cyen Jiang Cyang Jiao Cyao Jing Cing Jiong Cyong Jiu Cyou Juan Cüen Jue Cüe Hua Huva Huan Huvan Huang Huvang Hui Huey Huo Huvo Heng Hıng Feng Fıng Meng Mıng Peng Pıng Teng Tıng Deng Dıng Leng Lıng Geng Gıng Keng Kıng Beng Bıng Neng Nıng Zeng Dzıng Seng Sıng Liao Lyao Liang Lyang Lian Lyen Lie Lye Liu Lyou Lue Lüe Lve Lüe Niao Nyao Niang Nyang Nian Nyen Nie Nye Niu Nyou Nve Nüe Biao Byao Bian Byen Bie Bye Piao Pyao Pian Pyen Pie Pye Miao Myao Mian Myen Mie Mye Diao Dyao Dian Dyen Die Dye Diu Dyou Tiao Tyao Tian Tyen Tie Tye Yuan Yüen Yue Yüe Zei Dzey Zong Dzong Zou Dzou Zu Dzu Zuan Dzuan Zui Dzuey Zun Dzun Zuo Dzuo Cen Tsın Cui Tsuey Reng Rıng Rui Ruey Gui Guey Kui Kuey Dui Duey Tui Tuey Sui Suey Xi Şi Qi Çi Qu Çü Xu Şü Wu Vu Wo Vo Wa Va"
    private const val ambiguous = "Ji Ci Jin Cin Jie Cye Ju Cü Jun Cün Yu Yü Ren Rın Ri Rı Cai Tsay Zai Dzay Zao Dzao Zan Dzan Zang Dzang Zi Dzı Cao Tsao Sha Şa Shan Şan Shi Şı Shu Şu Cha Ça Chan Çan Chi Çı Chai Çay"
}
