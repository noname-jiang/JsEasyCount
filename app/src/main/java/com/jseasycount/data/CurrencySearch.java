/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 添加币种时的候选搜索：本地常用币种词库 + 联网返回的英文名称。
 * 本地词库保证断网也能识别常见的中文名（韩元、泰铢等）。
 */
public final class CurrencySearch {

    public static final class Entry {

        public final String code;

        public final String name;

        public final String symbol;

        public final String english;

        Entry(String code, String name, String symbol, String english) {
            this.code = code;
            this.name = name;
            this.symbol = symbol;
            this.english = english;
        }

        public String label() {
            return name + " " + symbol;
        }
    }

    /** code, 中文名, 符号, 英文名 */
    private static final String[][] LOCAL = {
            {"CNY", "人民币", "¥", "Chinese Yuan"},
            {"USD", "美元", "$", "US Dollar"},
            {"EUR", "欧元", "€", "Euro"},
            {"JPY", "日元", "¥", "Japanese Yen"},
            {"GBP", "英镑", "£", "British Pound"},
            {"HKD", "港元", "HK$", "Hong Kong Dollar"},
            {"SGD", "新加坡元", "S$", "Singapore Dollar"},
            {"AUD", "澳元", "A$", "Australian Dollar"},
            {"CAD", "加元", "C$", "Canadian Dollar"},
            {"CHF", "瑞士法郎", "CHF", "Swiss Franc"},
            {"KRW", "韩元", "₩", "South Korean Won"},
            {"TWD", "新台币", "NT$", "New Taiwan Dollar"},
            {"MOP", "澳门元", "MOP$", "Macanese Pataca"},
            {"INR", "印度卢比", "₹", "Indian Rupee"},
            {"THB", "泰铢", "฿", "Thai Baht"},
            {"MYR", "马来西亚林吉特", "RM", "Malaysian Ringgit"},
            {"IDR", "印尼盾", "Rp", "Indonesian Rupiah"},
            {"PHP", "菲律宾比索", "₱", "Philippine Peso"},
            {"VND", "越南盾", "₫", "Vietnamese Dong"},
            {"RUB", "俄罗斯卢布", "₽", "Russian Ruble"},
            {"TRY", "土耳其里拉", "₺", "Turkish Lira"},
            {"BRL", "巴西雷亚尔", "R$", "Brazilian Real"},
            {"MXN", "墨西哥比索", "Mex$", "Mexican Peso"},
            {"ZAR", "南非兰特", "R", "South African Rand"},
            {"AED", "阿联酋迪拉姆", "د.إ", "UAE Dirham"},
            {"SAR", "沙特里亚尔", "﷼", "Saudi Riyal"},
            {"SEK", "瑞典克朗", "kr", "Swedish Krona"},
            {"NOK", "挪威克朗", "kr", "Norwegian Krone"},
            {"DKK", "丹麦克朗", "kr", "Danish Krone"},
            {"PLN", "波兰兹罗提", "zł", "Polish Zloty"},
            {"CZK", "捷克克朗", "Kč", "Czech Koruna"},
            {"HUF", "匈牙利福林", "Ft", "Hungarian Forint"},
            {"NZD", "新西兰元", "NZ$", "New Zealand Dollar"},
            {"ILS", "以色列新谢克尔", "₪", "Israeli New Shekel"},
            {"EGP", "埃及镑", "E£", "Egyptian Pound"},
            {"NGN", "尼日利亚奈拉", "₦", "Nigerian Naira"},
            {"PKR", "巴基斯坦卢比", "₨", "Pakistani Rupee"},
            {"BDT", "孟加拉塔卡", "৳", "Bangladeshi Taka"},
            {"LKR", "斯里兰卡卢比", "₨", "Sri Lankan Rupee"},
            {"KHR", "柬埔寨瑞尔", "៛", "Cambodian Riel"},
            {"MMK", "缅甸元", "K", "Myanmar Kyat"},
            {"NPR", "尼泊尔卢比", "₨", "Nepalese Rupee"},
    };

    private CurrencySearch() {
    }

    public static List<Entry> search(String query, Map<String, String> onlineNames) {
        List<Entry> result = new ArrayList<>();
        String key = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) {
            return result;
        }
        Map<String, Entry> merged = new LinkedHashMap<>();
        for (String[] item : LOCAL) {
            merged.put(item[0], new Entry(item[0], item[1], item[2], item[3]));
        }
        if (onlineNames != null) {
            for (Map.Entry<String, String> online : onlineNames.entrySet()) {
                String code = online.getKey();
                if (merged.containsKey(code)) {
                    continue;
                }
                merged.put(code, new Entry(code, online.getValue(), code, online.getValue()));
            }
        }
        for (Entry entry : merged.values()) {
            if (matches(entry, key) && result.size() < 8) {
                result.add(entry);
            }
        }
        return result;
    }

    private static boolean matches(Entry entry, String key) {
        return entry.code.toLowerCase(Locale.ROOT).startsWith(key)
                || entry.name.toLowerCase(Locale.ROOT).contains(key)
                || (entry.english != null && entry.english.toLowerCase(Locale.ROOT).contains(key));
    }
}
