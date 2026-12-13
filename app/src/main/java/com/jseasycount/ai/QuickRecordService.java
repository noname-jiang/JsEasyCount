/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;
import android.net.Uri;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.CurrencyRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.domain.Currencies;
import com.jseasycount.util.Dates;



import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 一句话记账：把自然语言交给模型，解析成结构化流水；名称到 id 的匹配在本机完成，
 * 模型只负责理解语义，避免臆造 id。
 */
public final class QuickRecordService {

    private final Context context;

    private final CategoryRepository categoryRepo = new CategoryRepository();

    private final LedgerRepository ledgerRepo = new LedgerRepository();

    private final AccountRepository accountRepo = new AccountRepository();

    private final TagRepository tagRepo = new TagRepository();

    private final CurrencyRepository currencyRepo = new CurrencyRepository();

    private final TransactionRepository txRepo = new TransactionRepository();

    /** 解析结果，字段全部可直接展示 */
    public static final class Draft {

        public String type = "expense";

        public long amountCents;

        public Long categoryId;

        public String categoryName = "";

        public long ledgerId;

        public String ledgerName = "";

        public String currency = "CNY";

        public Long accountId;

        public String accountName = "";

        public long happenedAt = System.currentTimeMillis();

        public String note = "";

        /** 模型识别到的标签（只接受已存在的标签） */
        public List<Long> tagIds = new ArrayList<>();

        public List<String> tagNames = new ArrayList<>();

        /** 需要额外提示一句时用的文案资源 id（例如本地没认准、已回退在线）；0 表示不用提示 */
        public int noticeRes;
    }

    public QuickRecordService(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * 一句话 → 结构化流水。
     *
     * <p>启用了本地规则解析开关打开时走 {@link LocalQuickParser}：整段解析留在本机，
     * 不产生任何网络请求；否则走用户自己配置的在线接口。</p>
     */
    public Draft parse(String sentence) throws AiClient.AiException {
        if (Prefs.get(context).onDeviceEnabled()) {
            return fromJson(LocalQuickParser.parse(context, sentence), sentence);
        }
        AiConfig config = AiConfig.load(context);
        List<JSONObject> messages = new ArrayList<>();
        messages.add(AiClient.message("system", buildSystemPrompt()));
        messages.add(AiClient.message("user", sentence));
        AiClient.Reply reply = new AiClient().chat(config, messages, null);
        return fromJson(reply.content, sentence);
    }

    /**
     * 账单截图 → 结构化流水。
     *
     * <p>两条路，按能力择优：<br>
     * 1）装了本地 OCR 资源包 → 图交给资源包读成文字行，再由 {@link LocalBillParser} 在本机解析。
     * 不联网、不花 token，一般几百毫秒；<br>
     * 2）没装，或本地没认出金额 → 走用户配置的在线多模态接口。此时会在结果上带一句提示，
     * 让用户知道这一笔用的是在线模型。</p>
     *
     * <p>图片不落盘：本地路径是内存里的 JPEG 字节过 Binder，在线路径是 base64 进请求体。</p>
     */
    public Draft parseImage(Uri uri) throws AiClient.AiException {
        AiConfig config = AiConfig.load(context);
        boolean packReady = OcrPackClient.ready(context);
        // 上次「测试」测出来这个在线模型看不看得懂图；没测过为 null，照常尝试
        Boolean onlineVision = AiCapability.visionSupported(context);
        if (packReady) {
            Draft local = parseImageLocal(uri);
            if (local != null) {
                return local;
            }
            // 本地没认准：有在线配置且（没测过 / 测过支持识图）就兜底，否则明确说清缺什么
            if (!config.configured()) {
                throw new AiClient.AiException("IMAGE_LOCAL_MISSED");
            }
            if (Boolean.FALSE.equals(onlineVision)) {
                throw new AiClient.AiException("IMAGE_LOCAL_MISSED_VISION_OFF");
            }
            Draft fallback = parseImageOnline(config, uri);
            fallback.noticeRes = R.string.image_local_missed;
            return fallback;
        }
        if (!config.configured()) {
            throw new AiClient.AiException("IMAGE_NEED_ONLINE");
        }
        if (Boolean.FALSE.equals(onlineVision)) {
            // 已知不支持识图就别白传一张图、白等一次超时
            throw new AiClient.AiException("IMAGE_NEED_VISION");
        }
        return parseImageOnline(config, uri);
    }

    /** 本地识图 + 本地解析；认不出金额返回 null，交给调用方决定回退还是提示 */
    private Draft parseImageLocal(Uri uri) throws AiClient.AiException {
        long t0 = System.currentTimeMillis();
        try {
            byte[] jpeg = BillImage.jpegBytes(context, uri);
            OcrPackClient.Ocr ocr = OcrPackClient.read(context, jpeg);
            LocalBillParser.Bill bill = LocalBillParser.parse(ocr.lines, ocr.height, System.currentTimeMillis());
            if (bill == null) {
                return null;
            }
            android.util.Log.d("JsSpeed", "image local total=" + (System.currentTimeMillis() - t0) + "ms");
            return fromBill(bill);
        } catch (Exception e) {
            // 资源包被杀、版本不对、图解码失败都算「本地没搞定」，由上层兜底
            android.util.Log.w("JsSpeed", "image local failed: " + e);
            return null;
        }
    }

    /** 本地解析结果 → Draft：账本、币种、分类都按库里现有的名字去匹配 */
    private Draft fromBill(LocalBillParser.Bill bill) {
        Draft draft = new Draft();
        draft.type = bill.type;
        draft.amountCents = bill.amountCents;
        draft.happenedAt = bill.happenedAt;
        draft.note = bill.note == null || bill.note.trim().isEmpty()
                ? L10n.s(R.string.image_record_note_default) : bill.note;

        Ledger ledger = resolveLedger("");
        draft.ledgerId = ledger == null ? Prefs.get(context).ledgerId() : ledger.id;
        draft.ledgerName = ledger == null ? "" : ledger.name;
        draft.currency = ledger == null || ledger.currency == null || ledger.currency.isEmpty()
                ? "CNY" : ledger.currency;

        Category category = resolveCategory(draft.type, bill.category);
        if (category != null) {
            draft.categoryId = category.id;
            draft.categoryName = category.name;
        }
        return draft;
    }

    private Draft parseImageOnline(AiConfig config, Uri uri) throws AiClient.AiException {
        String dataUrl = BillImage.dataUrl(context, uri);
        List<JSONObject> messages = new ArrayList<>();
        messages.add(AiClient.message("system", buildImageSystemPrompt()));
        messages.add(AiClient.imageMessage("user",
                "Read this bill screenshot and reply with the JSON for the single payment it shows.", dataUrl));
        AiClient.Reply reply = new AiClient().chat(config, messages, null);
        Draft draft = fromJson(reply.content, "");
        if (draft.note == null || draft.note.trim().isEmpty()) {
            draft.note = L10n.s(R.string.image_record_note_default);
        }
        // 图上没认出金额时不要静默记 0 元账：留给调用方决定是退回确认弹窗还是提示重试
        return draft;
    }

    /** 把模型返回的 JSON 文本转成 Draft，不做网络请求，便于单测 */
    public Draft fromJson(String content, String sentence) throws AiClient.AiException {
        String json = extractJson(content);
        if (json == null) {
            throw new AiClient.AiException("AI_PARSE_FAILED");
        }
        JSONObject object;
        try {
            object = new JSONObject(json);
        } catch (JSONException e) {
            throw new AiClient.AiException("AI_PARSE_FAILED");
        }
        Draft draft = new Draft();
        draft.type = "income".equals(object.optString("type")) ? "income" : "expense";
        double amount = object.optDouble("amount", 0);
        draft.amountCents = Math.round(Math.abs(amount) * 100);
        draft.note = object.optString("note", sentence);
        if (draft.note == null || draft.note.trim().isEmpty()) {
            draft.note = sentence;
        }
        draft.happenedAt = parseDateTime(object.optString("date", ""),
                object.optString("time", ""));

        Ledger ledger = resolveLedger(object.optString("ledger", ""));
        draft.ledgerId = ledger == null ? Prefs.get(context).ledgerId() : ledger.id;
        draft.ledgerName = ledger == null ? "" : ledger.name;
        String ledgerCurrency = ledger == null || ledger.currency == null || ledger.currency.isEmpty()
                ? "CNY" : ledger.currency;
        draft.currency = resolveCurrency(object.optString("currency", ""), ledgerCurrency);

        Category category = resolveCategory(draft.type, object.optString("category", ""));
        if (category != null) {
            draft.categoryId = category.id;
            draft.categoryName = category.name;
        }

        Account account = resolveAccount(object.optString("account", ""));
        if (account != null) {
            draft.accountId = account.id;
            draft.accountName = account.name;
        }
        resolveTags(draft, object.opt("tags"));
        return draft;
    }

    public long save(Draft draft, List<Long> tagIds) {
        TransactionEntity tx = new TransactionEntity();
        tx.ledgerId = draft.ledgerId;
        tx.type = draft.type;
        tx.amount = draft.amountCents;
        tx.currency = draft.currency == null || draft.currency.isEmpty()
                ? "CNY" : draft.currency;
        tx.categoryId = draft.categoryId;
        tx.accountId = draft.accountId;
        tx.toAccountId = null;
        tx.happenedAt = draft.happenedAt;
        tx.note = draft.note;
        tx.excludeFromStats = false;
        tx.excludeFromBudget = false;
        return txRepo.save(tx, tagIds);
    }

    // ---- 名称匹配（模型不返回 id，只返回名字） ----

    public Category resolveCategory(String kind, String query) {
        List<Category> all = categoryRepo.byKind(kind);
        if (all.isEmpty()) {
            return null;
        }
        String target = normalize(query);
        Category best = null;
        if (!target.isEmpty()) {
            String path = "";
            for (Category category : all) {
                if (category.parentId == null) {
                    path = normalize(category.name);
                }
                String full = category.parentId == null ? path : path + "/" + normalize(category.name);
                if (full.equals(target)) {
                    return category;
                }
            }
            // 只用叶子名或父名匹配，例如「午饭」→「午餐」「餐饮」
            for (Category category : all) {
                String name = normalize(category.name);
                if (name.equals(target)) {
                    if (category.parentId != null) {
                        return category;
                    }
                    best = category;
                }
            }
            if (best == null) {
                for (Category category : all) {
                    String name = normalize(category.name);
                    if (!name.isEmpty() && (target.contains(name) || name.contains(target))) {
                        if (category.parentId != null) {
                            return category;
                        }
                        if (best == null) {
                            best = category;
                        }
                    }
                }
            }
        }
        if (best != null) {
            return best;
        }
        // 兜底：优先中英文的「其他」，否则第一个父分类
        for (Category category : all) {
            if (category.parentId == null) {
                String name = normalize(category.name);
                if ("其他".equals(name) || "other".equals(name)) {
                    return category;
                }
            }
        }
        for (Category category : all) {
            if (category.parentId == null) {
                return category;
            }
        }
        return all.get(0);
    }

    public Ledger resolveLedger(String query) {
        String target = normalize(query);
        List<Ledger> ledgers = ledgerRepo.all();
        if (ledgers.isEmpty()) {
            return null;
        }
        if (!target.isEmpty()) {
            for (Ledger ledger : ledgers) {
                if (normalize(ledger.name).equals(target)) {
                    return ledger;
                }
            }
            for (Ledger ledger : ledgers) {
                if (normalize(ledger.name).contains(target) || target.contains(normalize(ledger.name))) {
                    return ledger;
                }
            }
        }
        long current = Prefs.get(context).ledgerId();
        for (Ledger ledger : ledgers) {
            if (ledger.id == current) {
                return ledger;
            }
        }
        return ledgers.get(0);
    }

    /** 币种名 / ISO 代码 / 英文名 → 币种代码；认不出来时回落到账本币种。 */
    public String resolveCurrency(String query, String fallback) {
        String defaultCode = fallback == null || fallback.isEmpty() ? "CNY" : fallback;
        String target = normalize(query);
        if (target.isEmpty()) {
            return defaultCode;
        }
        List<Currency> currencies = currencyRepo.all();
        for (Currency currency : currencies) {
            if (target.equals(normalize(currency.code))
                    || target.equals(normalize(currency.name))
                    || target.equals(normalize(currency.englishName))
                    || target.equals(normalize(Currencies.symbol(currency.code)))) {
                return currency.code;
            }
        }
        for (Currency currency : currencies) {
            String name = normalize(currency.name);
            String english = normalize(currency.englishName);
            if ((!name.isEmpty() && target.contains(name))
                    || (!english.isEmpty() && target.contains(english))) {
                return currency.code;
            }
        }
        // 个别模型会直接给 "$" / "¥" 这类符号，按常见含义兜底；有歧义时优先美元/人民币
        if ("$".equals(target) || "us$".equals(target)) {
            return "USD";
        }
        if ("¥".equals(target) || "￥".equals(target)) {
            return "CNY";
        }
        return defaultCode;
    }

    /** 把模型返回的标签名解析成已有标签；不存在的标签不自动创建，避免误建。 */
    private void resolveTags(Draft draft, Object rawTags) {
        List<String> wanted = tagNames(rawTags);
        if (wanted.isEmpty()) {
            return;
        }
        List<Tag> all = tagRepo.all();
        for (String wantedName : wanted) {
            String target = normalize(wantedName);
            if (target.isEmpty()) {
                continue;
            }
            for (Tag tag : all) {
                if (target.equals(normalize(tag.name))) {
                    if (!draft.tagIds.contains(tag.id)) {
                        draft.tagIds.add(tag.id);
                        draft.tagNames.add(tag.name);
                    }
                    break;
                }
            }
        }
    }

    private static List<String> tagNames(Object raw) {
        List<String> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        if (raw instanceof JSONArray) {
            JSONArray array = (JSONArray) raw;
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty() && !result.contains(value)) {
                    result.add(value);
                }
            }
            return result;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equals(text)) {
            return result;
        }
        for (String part : text.split("[,，、#]+")) {
            String value = part.trim();
            if (!value.isEmpty() && !result.contains(value)) {
                result.add(value);
            }
        }
        return result;
    }

    public Account resolveAccount(String query) {
        List<Account> accounts = accountRepo.visible();
        if (accounts.isEmpty()) {
            return null;
        }
        String target = normalize(query);
        if (!target.isEmpty()) {
            for (Account account : accounts) {
                if (normalize(account.name).equals(target)) {
                    return account;
                }
            }
            for (Account account : accounts) {
                if (normalize(account.name).contains(target) || target.contains(normalize(account.name))) {
                    return account;
                }
            }
        }
        long preferred = Prefs.get(context).defaultAccount("expense");
        for (Account account : accounts) {
            if (account.id == preferred) {
                return account;
            }
        }
        return accounts.get(0);
    }

    // ---- 提示词 ----

    private String buildSystemPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("You convert one sentence of a user's daily spending/income into a single ledger entry.\n");
        builder.append("Today is ").append(dateString(System.currentTimeMillis()))
                .append(' ').append(clockString(System.currentTimeMillis())).append(".\n");
        appendContext(builder);
        builder.append("Rules:\n");
        builder.append("1. type is \"expense\" unless the sentence clearly describes income (salary, refund, received money).\n");
        builder.append("2. amount is a positive number in the units of the chosen currency. If no amount is mentioned, use 0.\n");
        builder.append("3. category must be one of the listed paths, written exactly as listed (use the child when it fits).\n");
        builder.append("4. date must be resolved from relative words (today/yesterday/the day before/前天/上周五) and formatted yyyy-MM-dd; default today.\n");
        builder.append("5. time must be 24-hour HH:mm:ss. Resolve 上午/下午/晚上/中午/点半 and clock times; default to the current time when not mentioned.\n");
        builder.append("6. currency must be an ISO code from the Currencies list. Use the currency explicitly mentioned (美元/欧元/日元/港元/澳元/人民币 etc.); otherwise use the chosen ledger's currency.\n");
        builder.append("7. tags must be an array of existing tag names from the Tags list; use [] when none is mentioned or no listed tag matches.\n");
        builder.append("8. ledger and account must be chosen from the lists; if unsure, use your best match.\n");
        builder.append("9. note is the user's sentence, copied verbatim.\n");
        builder.append("Reply with ONLY a JSON object, no markdown:\n");
        builder.append("{\"type\":\"expense\",\"amount\":35.5,\"category\":\"餐饮/午餐\",\"ledger\":\"日常账本\","
                + "\"account\":\"现金\",\"currency\":\"CNY\",\"date\":\"2026-12-06\",\"time\":\"18:25:00\","
                + "\"tags\":[\"出差\"],\"note\":\"今天晚上6点25分午饭花了35\"}");
        return builder.toString();
    }

    /**
     * 图片记账的提示词：同一套账本/分类/账户清单，换成「看懂一张账单截图」的任务。
     * 重点写清楚金额、收支方向、时间、备注各该取图上哪一处，并明确忽略状态栏与订单号。
     */
    private String buildImageSystemPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("You read one screenshot of a payment or bill page (Alipay, WeChat Pay, bank, or shop receipt) ");
        builder.append("and turn the ONE payment it shows into a single ledger entry.\n");
        builder.append("Today is ").append(dateString(System.currentTimeMillis()))
                .append(' ').append(clockString(System.currentTimeMillis())).append(".\n");
        appendContext(builder);
        builder.append("Rules:\n");
        builder.append("1. amount is the amount actually paid: look for 实付/付款金额/合计/交易金额/消费金额. "
                + "Ignore 原价/优惠/立减/红包/余额/剩余/积分, and never pick a number that is not money.\n");
        builder.append("2. type is \"expense\" unless the page clearly shows 收款/退款/到账/收入/入账.\n");
        builder.append("3. date and time come from the transaction time printed on the page. "
                + "Never read the clock in the status bar. If no time is visible, use today and the current time.\n");
        builder.append("4. category must be one of the listed paths, chosen from the merchant name or what was bought.\n");
        builder.append("5. account must be one of the listed accounts; 余额宝/花呗/零钱/微信零钱/银行卡(尾号) should map to it.\n");
        builder.append("6. note is the merchant or payee name (收款方/商户名称/商品), at most 24 characters, no order number.\n");
        builder.append("7. Ignore order numbers, phone numbers, card tails, coupons and status bar text entirely.\n");
        builder.append("8. If the screenshot shows several payments, only take the latest/only one clearly presented.\n");
        builder.append("Reply with ONLY a JSON object, no markdown:\n");
        builder.append("{\"type\":\"expense\",\"amount\":35.5,\"category\":\"餐饮/午餐\",\"ledger\":\"日常账本\","
                + "\"account\":\"花呗\",\"currency\":\"CNY\",\"date\":\"2026-12-06\",\"time\":\"18:25:00\","
                + "\"tags\":[],\"note\":\"美团外卖\"}");
        return builder.toString();
    }

    /** 两份提示词共用的清单段：账本、币种、标签、分类、账户 */
    private void appendContext(StringBuilder builder) {
        builder.append("Ledgers: ").append(joinNames(ledgerNames())).append(".\n");
        builder.append("Currencies: ").append(joinNames(currencyNames())).append(".\n");
        builder.append("Tags: ").append(joinNames(existingTagNames())).append(".\n");
        builder.append("Expense categories (parent/child): ").append(joinNames(categoryPaths("expense"))).append(".\n");
        builder.append("Income categories (parent/child): ").append(joinNames(categoryPaths("income"))).append(".\n");
        builder.append("Accounts: ").append(joinNames(accountNames())).append(".\n");
    }

    private List<String> ledgerNames() {
        List<String> names = new ArrayList<>();
        for (Ledger ledger : ledgerRepo.all()) {
            String code = ledger.currency == null || ledger.currency.isEmpty()
                    ? "CNY" : ledger.currency;
            names.add(ledger.name + " (" + code + ")");
        }
        return names;
    }

    private List<String> currencyNames() {
        List<String> names = new ArrayList<>();
        for (Currency currency : currencyRepo.all()) {
            names.add(currency.name + " (" + currency.code + ")");
        }
        return names;
    }

    private List<String> existingTagNames() {
        List<String> names = new ArrayList<>();
        for (Tag tag : tagRepo.all()) {
            names.add(tag.name);
        }
        return names;
    }

    private String clockString(long time) {
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(time));
    }

    private List<String> accountNames() {
        List<String> names = new ArrayList<>();
        for (Account account : accountRepo.visible()) {
            names.add(account.name);
        }
        return names;
    }

    private List<String> categoryPaths(String kind) {
        List<Category> all = categoryRepo.byKind(kind);
        List<String> paths = new ArrayList<>();
        String parentName = "";
        for (Category category : all) {
            if (category.parentId == null) {
                parentName = category.name;
                paths.add(category.name);
            } else {
                paths.add(parentName + "/" + category.name);
            }
        }
        return paths;
    }

    private String joinNames(List<String> values) {
        if (values.isEmpty()) {
            return "(none)";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(values.get(i));
        }
        return builder.toString();
    }

    private String dateString(long time) {
        return Dates.day(time);
    }

    /** 把日期和可选的时间拼成时间戳；没给时间时沿用当前时分秒。 */
    private long parseDateTime(String dateText, String timeText) {
        Calendar calendar = Calendar.getInstance();
        String date = dateText == null ? "" : dateText.trim();
        String time = timeText == null ? "" : timeText.trim();
        long day = -1;
        if (date.length() >= 10) {
            day = Dates.parseDay(date.substring(0, 10));
            if (day >= 0) {
                calendar.setTimeInMillis(day);
            }
            if (time.isEmpty() && date.length() > 10) {
                time = date.substring(10).trim();
            }
        }
        int[] clock = parseClock(time);
        if (clock != null) {
            calendar.set(Calendar.HOUR_OF_DAY, clock[0]);
            calendar.set(Calendar.MINUTE, clock[1]);
            calendar.set(Calendar.SECOND, clock[2]);
            calendar.set(Calendar.MILLISECOND, 0);
        } else if (day >= 0) {
            // 只改了日期：保留当前的时分秒，和系统日期选择器的习惯一致
            Calendar now = Calendar.getInstance();
            calendar.set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY));
            calendar.set(Calendar.MINUTE, now.get(Calendar.MINUTE));
            calendar.set(Calendar.SECOND, now.get(Calendar.SECOND));
        }
        return calendar.getTimeInMillis();
    }

    /** HH:mm / HH:mm:ss → [时, 分, 秒]，格式不对返回 null */
    private static int[] parseClock(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        Matcher matcher = Pattern.compile("(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?")
                .matcher(text);
        if (!matcher.find()) {
            return null;
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        int second = matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3));
        if (hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return new int[]{hour, minute, second};
    }

    /** 模型偶尔会包一层 ```json，这里只取第一个 { 到最后一个 } */
    static String extractJson(String content) {
        if (content == null) {
            return null;
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return content.substring(start, end + 1);
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT).replace(" ", "");
    }

    /** 供 AI 工具复用：按名字记一笔，支持币种、时间与标签 */
    public long addByNames(String type, long amountCents, String categoryName, String ledgerName,
                           String accountName, String date, String time, String currency,
                           String tags, String note) {
        Draft draft = new Draft();
        draft.type = "income".equals(type) ? "income" : "expense";
        draft.amountCents = amountCents;
        Category category = resolveCategory(draft.type, categoryName);
        if (category != null) {
            draft.categoryId = category.id;
            draft.categoryName = category.name;
        }
        Ledger ledger = resolveLedger(ledgerName);
        draft.ledgerId = ledger == null ? Prefs.get(context).ledgerId() : ledger.id;
        draft.ledgerName = ledger == null ? "" : ledger.name;
        String ledgerCurrency = ledger == null || ledger.currency == null || ledger.currency.isEmpty()
                ? "CNY" : ledger.currency;
        draft.currency = resolveCurrency(currency, ledgerCurrency);
        Account account = resolveAccount(accountName);
        if (account != null) {
            draft.accountId = account.id;
            draft.accountName = account.name;
        }
        draft.happenedAt = parseDateTime(date, time);
        draft.note = note == null ? "" : note;
        resolveTags(draft, tags);
        return save(draft, draft.tagIds);
    }
}
