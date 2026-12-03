package com.vae.semantics;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Zero-dependency lightweight Chinese Pinyin (full + initials) and synonym matcher
 * tailored for Minecraft items, mods, and RPG attribute names.
 */
public final class PinyinSearchHelper {
    private static final Map<Character, String> PINYIN_MAP = new HashMap<>();

    static {
        // Common Minecraft materials, equipment, weapons, magic & attribute Chinese characters
        put("攻", "gong"); put("击", "ji"); put("伤", "shang"); put("害", "hai");
        put("速", "su"); put("度", "du"); put("最", "zui"); put("大", "da");
        put("生", "sheng"); put("命", "ming"); put("值", "zhi"); put("血", "xue");
        put("量", "liang"); put("护", "hu"); put("甲", "jia"); put("防", "fang");
        put("御", "yu"); put("盔", "kui"); put("韧", "ren"); put("性", "xing");
        put("退", "tui"); put("抗", "kang"); put("移", "yi"); put("动", "dong");
        put("跑", "pao"); put("幸", "xing"); put("运", "yun"); put("飞", "fei");
        put("行", "xing"); put("游", "you"); put("泳", "yong"); put("距", "ju");
        put("离", "li"); put("触", "chu"); put("及", "ji"); put("重", "zhong");
        put("力", "li"); put("步", "bu"); put("高", "gao"); put("跳", "tiao");
        put("跃", "yue"); put("实", "shi"); put("体", "ti"); put("方", "fang");
        put("块", "kuai"); put("名", "ming"); put("称", "cheng"); put("法", "fa");
        put("术", "shu"); put("魔", "mo"); put("强", "qiang"); put("回", "hui");
        put("复", "fu"); put("冷", "leng"); put("却", "que"); put("缩", "suo");
        put("减", "jian"); put("吟", "yin"); put("唱", "chang"); put("施", "shi");
        put("放", "fang"); put("时", "shi"); put("间", "jian"); put("火", "huo");
        put("焰", "yan"); put("冰", "bing"); put("霜", "shuang"); put("雷", "lei");
        put("电", "dian"); put("神", "shen"); put("圣", "sheng"); put("末", "mo");
        put("影", "ying"); put("鲜", "xian"); put("唤", "huan"); put("自", "zi");
        put("然", "ran"); put("幽", "you"); put("匿", "ni"); put("召", "zhao");
        put("通", "tong"); put("用", "yong"); put("元", "yuan"); put("素", "su");
        put("铁", "tie"); put("钻", "zuan"); put("石", "shi"); put("金", "jin");
        put("木", "mu"); put("下", "xia"); put("界", "jie"); put("合", "he");
        put("皮", "pi"); put("革", "ge"); put("锁", "suo"); put("链", "lian");
        put("剑", "jian"); put("斧", "fu"); put("镐", "gao"); put("锹", "qiao");
        put("锄", "chu"); put("弓", "gong"); put("弩", "nu"); put("杖", "zhang");
        put("书", "shu"); put("刀", "dao"); put("拔", "ba"); put("矛", "mao");
        put("枪", "qiang"); put("盾", "dun"); put("牌", "pai"); put("头", "tou");
        put("胸", "xiong"); put("腿", "tui"); put("靴", "xue"); put("子", "zi");
        put("帽", "mao"); put("戒", "jie"); put("指", "zhi"); put("项", "xiang");
        put("符", "fu"); put("饰", "shi"); put("品", "pin"); put("披", "pi");
        put("风", "feng"); put("手", "shou"); put("镯", "zhuo"); put("套", "tao");
        put("腰", "yao"); put("带", "dai"); put("暴", "bao"); put("率", "lv");
        put("穿", "chuan"); put("透", "tou"); put("吸", "xi"); put("闪", "shan");
        put("避", "bi"); put("治", "zhi"); put("疗", "liao"); put("挖", "wa");
        put("掘", "jue"); put("经", "jing"); put("验", "yan"); put("耐", "nai");
        put("久", "jiu"); put("无", "wu"); put("破", "po"); put("坏", "huai");
        put("槽", "cao"); put("位", "wei"); put("锻", "duan"); put("造", "zao");
        put("斩", "zhan"); put("杀", "sha"); put("耀", "yao"); put("魂", "hun");
        put("断", "duan"); put("基", "ji"); put("础", "chu"); put("倍", "bei");
        put("近", "jin"); put("战", "zhan"); put("远", "yuan"); put("程", "cheng");
        put("工", "gong"); put("具", "ju"); put("蓝", "lan"); put("红", "hong");
        put("绿", "lv"); put("紫", "zi"); put("白", "bai"); put("黑", "hei");
        put("黄", "huang"); put("青", "qing"); put("银", "yin"); put("铜", "tong");
        put("暗", "an"); put("光", "guang"); put("水", "shui"); put("土", "tu");
        put("毒", "du"); put("龙", "long"); put("王", "wang"); put("之", "zhi");
        put("刃", "ren"); put("锋", "feng"); put("极", "ji"); put("古", "gu");
        put("遗", "yi"); put("物", "wu"); put("宝", "bao"); put("珠", "zhu");
        put("晶", "jing"); put("星", "xing"); put("月", "yue"); put("日", "ri");
        put("天", "tian"); put("地", "di"); put("人", "ren"); put("心", "xin");
        put("眼", "yan"); put("翼", "yi"); put("翅", "chi"); put("爪", "zhao");
        put("牙", "ya"); put("骨", "gu"); put("鳞", "lin"); put("羽", "yu");
        put("长", "chang"); put("短", "duan"); put("轻", "qing"); put("双", "shuang");
        put("单", "dan"); put("副", "fu"); put("主", "zhu"); put("背", "bei");
        put("部", "bu"); put("脚", "jiao"); put("躯", "qu"); put("干", "gan");
        put("箭", "jian"); put("袋", "dai"); put("鞘", "qiao"); put("锤", "chui");
        put("镰", "lian"); put("匕", "bi"); put("首", "shou"); put("戟", "ji");
        put("棍", "gun"); put("棒", "bang"); put("鞭", "bian"); put("扇", "fan");
        put("琴", "qin"); put("笛", "di"); put("钟", "zhong"); put("镜", "jing");
        put("印", "yin"); put("卷", "juan"); put("轴", "zhou"); put("药", "yao");
        put("瓶", "ping"); put("果", "guo"); put("苹", "ping"); put("面", "mian");
        put("包", "bao"); put("肉", "rou"); put("鱼", "yu"); put("钓", "diao");
        put("竿", "gan"); put("剪", "jian"); put("打", "da"); put("火", "huo");
        put("刷", "shua"); put("望", "wang"); put("三", "san"); put("叉", "cha");
        put("海", "hai"); put("龟", "gui"); put("壳", "ke"); put("鞘", "qiao");
        put("翅", "chi"); put("不", "bu"); put("死", "si"); put("图", "tu");
        put("腾", "teng"); put("原", "yuan"); put("版", "ban"); put("全", "quan");
        put("已", "yi"); put("修", "xiu"); put("改", "gai"); put("特", "te");
        put("殊", "shu"); put("兼", "jian"); put("容", "rong"); put("数", "shu");
        put("据", "ju"); put("格", "ge"); put("技", "ji"); put("能", "neng");
        put("耐", "nai"); put("力", "li"); put("冲", "chong"); put("体", "ti");
        put("精", "jing"); put("灵", "ling"); put("恶", "e"); put("鬼", "gui");
        put("妖", "yao"); put("仙", "xian"); put("圣", "sheng"); put("骑", "qi");
        put("士", "shi"); put("战", "zhan"); put("法", "fa"); put("师", "shi");
        put("游", "you"); put("侠", "xia"); put("刺", "ci"); put("客", "ke");
        put("牧", "mu"); put("狂", "kuang"); put("坚", "jian"); put("盈", "ying");
        put("探", "tan"); put("索", "suo"); put("烈", "lie"); put("寒", "han");
        put("迅", "xun"); put("捷", "jie"); put("致", "zhi"); put("命", "ming");
        put("破", "po"); put("甲", "jia"); put("护", "hu"); put("盾", "dun");
        put("反", "fan"); put("伤", "shang"); put("连", "lian"); put("击", "ji");
        put("范", "fan"); put("围", "wei"); put("横", "heng"); put("扫", "sao");
        put("读", "du"); put("条", "tiao"); put("前", "qian"); put("摇", "yao");
        put("超", "chao"); put("级", "ji"); put("史", "shi"); put("诗", "shi");
        put("传", "chuan"); put("说", "shuo"); put("稀", "xi"); put("有", "you");
        put("普", "pu"); put("翠", "cui"); put("蓝", "lan"); put("红", "hong");
        put("曜", "yao"); put("黑", "hei"); put("曜", "yao"); put("紫", "zi");
        put("水", "shui"); put("晶", "jing"); put("秘", "mi"); put("奥", "ao");
        put("虚", "xu"); put("空", "kong"); put("深", "shen"); put("渊", "yuan");
        put("炼", "lian"); put("狱", "yu"); put("暮", "mu"); put("色", "se");
        put("灾", "zai"); put("变", "bian"); put("匠", "jiang"); put("魂", "hun");
        put("化", "hua"); put("械", "xie"); put("动", "dong"); put("机", "ji");
        put("永", "yong"); put("恒", "heng"); put("无", "wu"); put("尽", "jin");
        put("贪", "tan"); put("婪", "lan"); put("龙", "long"); put("研", "yan");
        put("血", "xue"); put("植", "zhi"); put("物", "wu"); put("森", "sen");
        put("林", "lin"); put("冰", "bing"); put("与", "yu"); put("歌", "ge");
    }

    private static void put(String ch, String py) {
        if (!ch.isEmpty()) {
            PINYIN_MAP.put(ch.charAt(0), py);
        }
    }

    private PinyinSearchHelper() {
    }

    public static String toFullPinyin(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(text.length() * 3);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String py = PINYIN_MAP.get(c);
            if (py != null) {
                sb.append(py);
            } else {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    public static String toInitials(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String py = PINYIN_MAP.get(c);
            if (py != null && !py.isEmpty()) {
                sb.append(py.charAt(0));
            } else if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    /**
     * Multi-token search matcher supporting:
     * - Direct substring match (Chinese or English)
     * - Full Pinyin match (e.g. "zuanshijian" -> "钻石剑")
     * - Pinyin initials match (e.g. "zsj" -> "钻石剑", "hyfq" -> "火焰法术强度")
     * - Synonyms list match (e.g. "蓝量", "MP", "CD")
     */
    public static boolean matches(String query, List<String> synonyms, String... fields) {
        if (query == null || query.isBlank()) return true;
        String[] tokens = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (String token : tokens) {
            if (token.isEmpty()) continue;
            if (!matchesSingleToken(token, synonyms, fields)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesSingleToken(String token, List<String> synonyms, String... fields) {
        for (String field : fields) {
            if (field == null || field.isEmpty()) continue;
            String lower = field.toLowerCase(Locale.ROOT);
            if (lower.contains(token)) return true;
            if (toInitials(field).contains(token)) return true;
            if (toFullPinyin(field).contains(token)) return true;
        }
        if (synonyms != null) {
            for (String syn : synonyms) {
                if (syn == null || syn.isEmpty()) continue;
                String lower = syn.toLowerCase(Locale.ROOT);
                if (lower.contains(token)) return true;
                if (toInitials(syn).contains(token)) return true;
                if (toFullPinyin(syn).contains(token)) return true;
            }
        }
        return false;
    }
}
