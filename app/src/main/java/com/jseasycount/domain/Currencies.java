/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.domain;

import com.jseasycount.data.entity.Currency;
import com.jseasycount.util.L10n;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 币种目录的内存快照。
 *
 * <p>界面上所有金额符号都从这里取，数据库加载完成后由仓储刷新一次；
 * 未加载时用内置的七种预设兜底，保证首帧不会把美元显示成人民币符号。</p>
 *
 * <p>符号规则：人民币、美元、欧元、英镑只用符号；日元、港元、澳元固定用
 * 「国际代码 + 符号」避免和常用符号撞车；用户自行添加的币种如果符号与已有
 * 币种重复，也自动补上代码。</p>
 */
public final class Currencies {

    /** 币种信息（只读）。 */
    public static final class Info {

        public final String code;

        public final String name;

        public final String symbol;

        public final double rateToCny;

        /** 预设币种的英文名；为空表示沿用 name */
        public final String englishName;

        Info(String code, String name, String symbol, double rateToCny) {
            this(code, name, symbol, rateToCny, null);
        }

        Info(String code, String name, String symbol, double rateToCny, String englishName) {
            this.code = code;
            this.name = name;
            this.symbol = symbol;
            this.rateToCny = rateToCny;
            this.englishName = englishName;
        }

        /** 按当前界面语言取币种名：中文用 name，其余用 englishName。 */
        public String displayName() {
            if (englishName == null || englishName.isEmpty()) {
                return name;
            }
            return L10n.locale().getLanguage().startsWith("zh") ? name : englishName;
        }

        /** 「人民币 ¥」「日元 JPY ¥」 */
        public String label() {
            return displayName() + " " + Currencies.symbol(code);
        }
    }

    /** 只用符号的四种主流币种 */
    private static final String[] SYMBOL_ONLY = {"CNY", "USD", "EUR", "GBP"};

    /** 固定用「代码 + 符号」的三种预设 */
    private static final String[] CODE_PREFIXED = {"JPY", "HKD", "AUD"};

    /** 预设七种（固定顺序），也是全新安装时的初始数据。 */
    private static final Info[] PRESETS = {
            new Info("CNY", "人民币", "¥", 1.0, "Chinese Yuan"),
            new Info("USD", "美元", "$", 7.10, "US Dollar"),
            new Info("EUR", "欧元", "€", 8.30, "Euro"),
            new Info("GBP", "英镑", "£", 9.55, "British Pound"),
            new Info("JPY", "日元", "¥", 0.0415, "Japanese Yen"),
            new Info("HKD", "港元", "$", 0.8522, "Hong Kong Dollar"),
            new Info("AUD", "澳元", "$", 4.39, "Australian Dollar"),
    };

    private static final String[] PRESET_ENGLISH = {
            "Chinese Yuan", "US Dollar", "Euro", "British Pound",
            "Japanese Yen", "Hong Kong Dollar", "Australian Dollar",
    };

    private static volatile List<Info> infos = presetInfos();

    private static volatile Map<String, Info> map = index(infos);

    private Currencies() {
    }

    private static List<Info> presetInfos() {
        List<Info> list = new ArrayList<>(PRESETS.length);
        Collections.addAll(list, PRESETS);
        return Collections.unmodifiableList(list);
    }

    private static Map<String, Info> index(List<Info> list) {
        Map<String, Info> result = new HashMap<>();
        for (Info info : list) {
            result.put(info.code, info);
        }
        return result;
    }

    /** 用数据库内容替换内存快照；顺序与数据库一致。 */
    public static void setAll(List<Currency> list) {
        if (list == null || list.isEmpty()) {
            infos = presetInfos();
            map = index(infos);
            return;
        }
        List<Info> built = new ArrayList<>(list.size());
        for (Currency currency : list) {
            built.add(new Info(currency.code,
                    currency.name == null || currency.name.isEmpty() ? currency.code : currency.name,
                    currency.symbol == null || currency.symbol.isEmpty() ? currency.code : currency.symbol,
                    currency.rateToCny, currency.englishName));
        }
        infos = Collections.unmodifiableList(built);
        map = index(infos);
    }

    /** 当前可选的币种列表（含用户添加的）。 */
    public static List<Info> all() {
        return infos;
    }

    public static boolean has(String code) {
        return code != null && map.containsKey(code);
    }

    public static Info info(String code) {
        Info info = code == null ? null : map.get(code);
        if (info != null) {
            return info;
        }
        // 未知币种：保留代码当符号，避免金额直接消失
        return new Info(code == null ? "CNY" : code,
                code == null ? "人民币" : code, code == null ? "¥" : code + " ", 1.0);
    }

    /** 金额前显示的符号：主流币种只用符号，必要时带代码防止重复。 */
    public static String symbol(String code) {
        Info info = info(code);
        if (isSymbolOnly(info.code)) {
            return info.symbol;
        }
        if (isCodePrefixed(info.code) || duplicateSymbol(info)) {
            return info.code + " " + info.symbol;
        }
        return info.symbol;
    }

    public static String name(String code) {
        return info(code).displayName();
    }

    /** 「人民币 ¥」「日元 JPY ¥」 */
    public static String label(String code) {
        return info(code).displayName() + " " + symbol(code);
    }

    /** 1 单位该币种折合多少人民币 */
    public static double rateToCny(String code) {
        return info(code).rateToCny;
    }

    private static boolean isSymbolOnly(String code) {
        for (String item : SYMBOL_ONLY) {
            if (item.equals(code)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCodePrefixed(String code) {
        for (String item : CODE_PREFIXED) {
            if (item.equals(code)) {
                return true;
            }
        }
        return false;
    }

    /** 除固定规则外，符号是否和别的币种撞车。 */
    private static boolean duplicateSymbol(Info target) {
        for (Info other : infos) {
            if (other.code.equals(target.code)) {
                continue;
            }
            if (other.symbol.equals(target.symbol)) {
                return true;
            }
        }
        return false;
    }

    /** 预设币种代码（固定顺序）。 */
    public static String[] presetCodes() {
        String[] codes = new String[PRESETS.length];
        for (int i = 0; i < PRESETS.length; i++) {
            codes[i] = PRESETS[i].code;
        }
        return codes;
    }

    public static boolean isPreset(String code) {
        for (Info info : PRESETS) {
            if (info.code.equals(code)) {
                return true;
            }
        }
        return false;
    }

    /** 预设币种出厂时的基础符号，用于修正旧库/旧备份里被改乱的符号。 */
    public static String baseSymbol(String code) {
        for (Info info : PRESETS) {
            if (info.code.equals(code)) {
                return info.symbol;
            }
        }
        return info(code).symbol;
    }

    /** 金额折算：分 → 分，按当前汇率快照，四舍五入到分。 */
    public static long convert(long cents, String from, String to) {
        String source = from == null || from.isEmpty() ? "CNY" : from;
        String target = to == null || to.isEmpty() ? "CNY" : to;
        if (source.equals(target)) {
            return cents;
        }
        double fromRate = rateToCny(source);
        double toRate = rateToCny(target);
        if (fromRate <= 0 || toRate <= 0) {
            return cents;
        }
        return BigDecimal.valueOf(cents)
                .multiply(BigDecimal.valueOf(fromRate))
                .divide(BigDecimal.valueOf(toRate), 0, RoundingMode.HALF_UP)
                .longValue();
    }

    /** 全新安装/迁移写入的初始币种数据。 */
    public static List<Currency> seed() {
        List<Currency> list = new ArrayList<>(PRESETS.length);
        for (int i = 0; i < PRESETS.length; i++) {
            Info info = PRESETS[i];
            Currency currency = new Currency();
            currency.code = info.code;
            currency.name = info.name;
            currency.symbol = info.symbol;
            currency.rateToCny = info.rateToCny;
            currency.preset = true;
            currency.sortOrder = i;
            currency.updatedAt = 0L;
            currency.englishName = PRESET_ENGLISH[i];
            list.add(currency);
        }
        return list;
    }
}
