package app.exteraless.chats;

import android.content.Context;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.utils.code.highlight.CodeHighlighting;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.URLSpanNoUnderline;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clean-room offline inline detector and tap-to-convert popup sheet for
 * measurement units, timezone-qualified times, and common currency amounts.
 *
 * <p>Performs zero network calls. Currency conversions use clearly labeled
 * static reference rates.</p>
 */
public final class InlineConvertersHelper {

    public static final String URL_PREFIX = "mgconv:";
    private static final int MAX_SPANS_PER_MESSAGE = 40;
    private static final String STATIC_RATES_DATE = "2026-12";

    private static final Pattern UNIT_PATTERN = Pattern.compile(
            "(?<![\\p{L}\\d/])([+-]?\\d{1,7}(?:[.,]\\d{1,4})?)\\s*"
                    + "(km/h|mph|км/ч|°\\s*[cCfFkKсСфФ]|℃|℉|celsius|fahrenheit|kelvin|"
                    + "km|км|mi|miles?|миль|миля|мили|cm|см|mm|мм|in|inch(?:es)?|дюйм(?:а|ов)?|"
                    + "ft|feet|foot|фут(?:а|ов)?|kg|кг|lbs?|фунт(?:а|ов)?|oz|унц(?:ия|ии|ий)?|"
                    + "gal|gallons?|гал(?:лон(?:а|ов)?)?|m|м|g|г|l|L|л)(?![\\p{L}\\d])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern TIME_PATTERN = Pattern.compile(
            "(?<![\\d:])([01]?\\d|2[0-3]):([0-5]\\d)(?:\\s*(AM|PM|am|pm))?\\s+"
                    + "(UTC(?:[+-]\\d{1,2}(?::\\d{2})?)?|GMT(?:[+-]\\d{1,2}(?::\\d{2})?)?|"
                    + "MSK|EST|EDT|CST|CDT|MST|MDT|PST|PDT|CET|CEST|EET|EEST|BST|IST|JST|KST|SGT|AEST|AEDT)"
                    + "(?![\\p{L}\\d])",
            Pattern.UNICODE_CASE
    );

    private static final Pattern CURRENCY_PREFIX_PATTERN = Pattern.compile(
            "(?<![\\p{L}\\d])([$€£¥₽₴₸₺₩₹])\\s*(\\d{1,12}(?:[.,\\s]\\d{3})*(?:[.,]\\d{1,2})?)(?![\\p{L}\\d])"
    );

    private static final Pattern CURRENCY_SUFFIX_PATTERN = Pattern.compile(
            "(?<![\\p{L}\\d])(\\d{1,12}(?:[.,\\s]\\d{3})*(?:[.,]\\d{1,2})?)\\s*"
                    + "([$€£¥₽₴₸₺₩₹]|USD|EUR|GBP|RUB|UAH|KZT|TRY|JPY|CNY|CAD|AUD|CHF|PLN|BRL|INR|KRW|руб\\.?|грн\\.?)(?![\\p{L}\\d])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    /** Static approximate USD exchange rates (1 USD = X currency). Offline only. */
    private static final Map<String, Double> USD_RATES;
    private static final String[] PREFERRED_TARGETS = {"USD", "EUR", "RUB", "GBP", "KZT", "UAH", "TRY", "CNY", "JPY"};
    private static final Map<String, String> CURRENCY_SYMBOLS;
    private static final Map<String, String> TIMEZONE_IDS;

    static {
        Map<String, Double> r = new LinkedHashMap<>();
        r.put("USD", 1.0);
        r.put("EUR", 0.92);
        r.put("GBP", 0.79);
        r.put("RUB", 92.0);
        r.put("UAH", 41.5);
        r.put("KZT", 495.0);
        r.put("TRY", 35.0);
        r.put("JPY", 155.0);
        r.put("CNY", 7.25);
        r.put("CAD", 1.40);
        r.put("AUD", 1.54);
        r.put("CHF", 0.88);
        r.put("PLN", 4.02);
        r.put("BRL", 5.85);
        r.put("INR", 84.5);
        r.put("KRW", 1400.0);
        USD_RATES = Collections.unmodifiableMap(r);

        Map<String, String> s = new HashMap<>();
        s.put("$", "USD");
        s.put("€", "EUR");
        s.put("£", "GBP");
        s.put("¥", "JPY");
        s.put("₽", "RUB");
        s.put("₴", "UAH");
        s.put("₸", "KZT");
        s.put("₺", "TRY");
        s.put("₩", "KRW");
        s.put("₹", "INR");
        s.put("руб", "RUB");
        s.put("руб.", "RUB");
        s.put("грн", "UAH");
        s.put("грн.", "UAH");
        CURRENCY_SYMBOLS = Collections.unmodifiableMap(s);

        Map<String, String> tz = new HashMap<>();
        tz.put("UTC", "UTC");
        tz.put("GMT", "GMT");
        tz.put("MSK", "Europe/Moscow");
        tz.put("EST", "GMT-5");
        tz.put("EDT", "GMT-4");
        tz.put("CST", "GMT-6");
        tz.put("CDT", "GMT-5");
        tz.put("MST", "GMT-7");
        tz.put("MDT", "GMT-6");
        tz.put("PST", "GMT-8");
        tz.put("PDT", "GMT-7");
        tz.put("CET", "GMT+1");
        tz.put("CEST", "GMT+2");
        tz.put("EET", "GMT+2");
        tz.put("EEST", "GMT+3");
        tz.put("BST", "GMT+1");
        tz.put("IST", "GMT+5:30");
        tz.put("JST", "GMT+9");
        tz.put("KST", "GMT+9");
        tz.put("SGT", "GMT+8");
        tz.put("AEST", "GMT+10");
        tz.put("AEDT", "GMT+11");
        TIMEZONE_IDS = Collections.unmodifiableMap(tz);
    }

    private InlineConvertersHelper() {
    }

    public static final class ConverterSpan extends URLSpanNoUnderline {
        public final String rawText;
        public final String payload;

        public ConverterSpan(String rawText, String payload) {
            super(URL_PREFIX + payload, false);
            this.rawText = rawText;
            this.payload = payload;
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            ds.setColor(ds.linkColor);
            ds.setUnderlineText(true);
        }
    }

    /**
     * Scans a message Spannable and attaches non-overlapping {@link ConverterSpan}s
     * for detected times, currencies, and measurement units.
     */
    public static void apply(CharSequence text) {
        if (!(text instanceof Spannable) || text.length() < 2) {
            return;
        }
        try {
            if (!ChatsConfig.inlineConverters()) {
                return;
            }
            if (!hasCandidateDigit(text)) {
                return;
            }
            Spannable spannable = (Spannable) text;
            int added = 0;

            added = applyTimes(spannable, added);
            added = applyCurrencies(spannable, CURRENCY_PREFIX_PATTERN, true, added);
            added = applyCurrencies(spannable, CURRENCY_SUFFIX_PATTERN, false, added);
            applyUnits(spannable, added);
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static boolean hasCandidateDigit(CharSequence text) {
        int len = Math.min(text.length(), 4096);
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                return true;
            }
        }
        return false;
    }

    private static boolean canPlaceSpan(Spannable s, int start, int end) {
        if (start < 0 || end <= start || end > s.length()) {
            return false;
        }
        URLSpan[] urls = s.getSpans(start, end, URLSpan.class);
        if (urls != null && urls.length > 0) {
            return false;
        }
        ClickableSpan[] clicks = s.getSpans(start, end, ClickableSpan.class);
        if (clicks != null && clicks.length > 0) {
            return false;
        }
        CodeHighlighting.Span[] codes = s.getSpans(start, end, CodeHighlighting.Span.class);
        if (codes != null && codes.length > 0) {
            return false;
        }
        AnimatedEmojiSpan[] emojis = s.getSpans(start, end, AnimatedEmojiSpan.class);
        return emojis == null || emojis.length == 0;
    }

    private static int applyTimes(Spannable s, int added) {
        if (added >= MAX_SPANS_PER_MESSAGE) {
            return added;
        }
        Matcher m = TIME_PATTERN.matcher(s);
        while (m.find() && added < MAX_SPANS_PER_MESSAGE) {
            int start = m.start();
            int end = m.end();
            if (!canPlaceSpan(s, start, end)) {
                continue;
            }
            int hour = parseIntSafe(m.group(1), -1);
            int minute = parseIntSafe(m.group(2), -1);
            String ampm = m.group(3);
            String tzRaw = m.group(4);
            if (hour < 0 || minute < 0 || tzRaw == null) {
                continue;
            }
            if (!TextUtils.isEmpty(ampm)) {
                if (hour < 1 || hour > 12) {
                    continue;
                }
                boolean pm = "PM".equalsIgnoreCase(ampm);
                if (hour == 12) {
                    hour = pm ? 12 : 0;
                } else if (pm) {
                    hour += 12;
                }
            }
            String tzId = resolveTimeZoneId(tzRaw);
            if (tzId == null) {
                continue;
            }
            String payload = "time|" + hour + "|" + minute + "|" + tzId + "|" + tzRaw.toUpperCase(Locale.US);
            s.setSpan(new ConverterSpan(s.subSequence(start, end).toString(), payload), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            added++;
        }
        return added;
    }

    private static int applyCurrencies(Spannable s, Pattern pattern, boolean symbolFirst, int added) {
        if (added >= MAX_SPANS_PER_MESSAGE) {
            return added;
        }
        Matcher m = pattern.matcher(s);
        while (m.find() && added < MAX_SPANS_PER_MESSAGE) {
            int start = m.start();
            int end = m.end();
            if (!canPlaceSpan(s, start, end)) {
                continue;
            }
            String numStr = symbolFirst ? m.group(2) : m.group(1);
            String curRaw = symbolFirst ? m.group(1) : m.group(2);
            String code = resolveCurrencyCode(curRaw);
            double amount = parseNumber(numStr);
            if (code == null || Double.isNaN(amount) || amount <= 0 || !USD_RATES.containsKey(code)) {
                continue;
            }
            String payload = "curr|" + amount + "|" + code;
            s.setSpan(new ConverterSpan(s.subSequence(start, end).toString(), payload), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            added++;
        }
        return added;
    }

    private static int applyUnits(Spannable s, int added) {
        if (added >= MAX_SPANS_PER_MESSAGE) {
            return added;
        }
        Matcher m = UNIT_PATTERN.matcher(s);
        while (m.find() && added < MAX_SPANS_PER_MESSAGE) {
            int start = m.start();
            int end = m.end();
            if (!canPlaceSpan(s, start, end)) {
                continue;
            }
            double value = parseNumber(m.group(1));
            String unitKey = normalizeUnit(m.group(2));
            if (Double.isNaN(value) || unitKey == null) {
                continue;
            }
            String rawUnit = m.group(2);
            if (rawUnit != null && rawUnit.length() == 1 && ("l".equalsIgnoreCase(rawUnit) || "m".equalsIgnoreCase(rawUnit) || "g".equalsIgnoreCase(rawUnit))) {
                if (value == 0 || Math.abs(value) > 100000) {
                    continue;
                }
            }
            String payload = "unit|" + value + "|" + unitKey;
            s.setSpan(new ConverterSpan(s.subSequence(start, end).toString(), payload), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            added++;
        }
        return added;
    }

    private static String resolveTimeZoneId(String raw) {
        String up = raw.toUpperCase(Locale.US);
        if (TIMEZONE_IDS.containsKey(up)) {
            return TIMEZONE_IDS.get(up);
        }
        if (up.startsWith("UTC+") || up.startsWith("UTC-")) {
            return "GMT" + up.substring(3);
        }
        if (up.startsWith("GMT+") || up.startsWith("GMT-")) {
            return up;
        }
        return null;
    }

    private static String resolveCurrencyCode(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        if (CURRENCY_SYMBOLS.containsKey(trimmed)) {
            return CURRENCY_SYMBOLS.get(trimmed);
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (CURRENCY_SYMBOLS.containsKey(lower)) {
            return CURRENCY_SYMBOLS.get(lower);
        }
        String upper = trimmed.toUpperCase(Locale.US);
        return USD_RATES.containsKey(upper) ? upper : null;
    }

    private static String normalizeUnit(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        String u = raw.replace(" ", "").toLowerCase(Locale.ROOT);
        switch (u) {
            case "km":
            case "км":
                return "km";
            case "mi":
            case "mile":
            case "miles":
            case "миль":
            case "миля":
            case "мили":
                return "mi";
            case "m":
            case "м":
                return "m";
            case "ft":
            case "foot":
            case "feet":
            case "фут":
            case "фута":
            case "футов":
                return "ft";
            case "cm":
            case "см":
                return "cm";
            case "mm":
            case "мм":
                return "mm";
            case "in":
            case "inch":
            case "inches":
            case "дюйм":
            case "дюйма":
            case "дюймов":
                return "in";
            case "kg":
            case "кг":
                return "kg";
            case "g":
            case "г":
                return "g";
            case "lb":
            case "lbs":
            case "фунт":
            case "фунта":
            case "фунтов":
                return "lb";
            case "oz":
            case "унция":
            case "унции":
            case "унций":
                return "oz";
            case "°c":
            case "°с":
            case "℃":
            case "celsius":
                return "c";
            case "°f":
            case "°ф":
            case "℉":
            case "fahrenheit":
                return "f";
            case "°k":
            case "kelvin":
                return "k";
            case "l":
            case "л":
                return "l";
            case "gal":
            case "gallon":
            case "gallons":
            case "гал":
            case "галлон":
            case "галлона":
            case "галлонов":
                return "gal";
            case "km/h":
            case "км/ч":
                return "kmh";
            case "mph":
                return "mph";
            default:
                return null;
        }
    }

    private static double parseNumber(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return Double.NaN;
        }
        String s = raw.trim().replace(" ", "").replace("\u00A0", "");
        int lastComma = s.lastIndexOf(',');
        int lastDot = s.lastIndexOf('.');
        if (lastComma > -1 && lastDot > -1) {
            if (lastComma > lastDot) {
                s = s.replace(".", "").replace(',', '.');
            } else {
                s = s.replace(",", "");
            }
        } else if (lastComma > -1) {
            int digitsAfter = s.length() - lastComma - 1;
            if (digitsAfter == 3 && s.indexOf(',') == lastComma && s.length() > 4) {
                s = s.replace(",", "");
            } else {
                s = s.replace(',', '.');
            }
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (TextUtils.isEmpty(raw)) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String fmt(double val) {
        double abs = Math.abs(val);
        String pattern = abs >= 1 ? "#,##0.##" : "0.####";
        DecimalFormat df = new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(val);
    }

    private static String fmtCurrency(double val, String code) {
        String pattern = ("JPY".equals(code) || "KRW".equals(code) || val >= 10000) ? "#,##0" : "#,##0.00";
        DecimalFormat df = new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(val) + " " + code;
    }

    private static final class ConversionRow {
        final String label;
        final String value;

        ConversionRow(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    public static void showConversionSheet(
            Context context,
            String rawText,
            String payload,
            int messageDate,
            Theme.ResourcesProvider resourcesProvider
    ) {
        if (context == null || TextUtils.isEmpty(payload)) {
            return;
        }
        String[] parts = payload.split("\\|");
        if (parts.length < 3) {
            return;
        }
        String kind = parts[0];
        String subtitle;
        String footerNote = null;
        List<ConversionRow> rows = new ArrayList<>();

        if ("unit".equals(kind)) {
            subtitle = LocaleController.getString(R.string.OEConverterTypeUnit);
            double value = parseNumber(parts[1]);
            buildUnitRows(value, parts[2], rows);
        } else if ("time".equals(kind) && parts.length >= 5) {
            subtitle = LocaleController.getString(R.string.OEConverterTypeTime);
            buildTimeRows(parseIntSafe(parts[1], 0), parseIntSafe(parts[2], 0), parts[3], parts[4], messageDate, rows);
        } else if ("curr".equals(kind)) {
            subtitle = LocaleController.getString(R.string.OEConverterTypeCurrency);
            double amount = parseNumber(parts[1]);
            buildCurrencyRows(amount, parts[2], rows);
            footerNote = LocaleController.formatString(R.string.OEConverterOfflineRatesNote, STATIC_RATES_DATE);
        } else {
            return;
        }

        if (rows.isEmpty()) {
            return;
        }

        BottomSheet.Builder builder = new BottomSheet.Builder(context, false, resourcesProvider);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(14), AndroidUtilities.dp(20), AndroidUtilities.dp(16));

        TextView badgeView = new TextView(context);
        badgeView.setText(subtitle.toUpperCase(Locale.getDefault()));
        badgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        badgeView.setTypeface(AndroidUtilities.bold());
        badgeView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider));
        container.addView(badgeView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

        TextView titleView = new TextView(context);
        titleView.setText(TextUtils.isEmpty(rawText) ? payload : rawText.trim());
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        container.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        ScrollView scrollView = new ScrollView(context);
        LinearLayout listLayout = new LinearLayout(context);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listLayout);

        for (ConversionRow row : rows) {
            LinearLayout rowView = new LinearLayout(context);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setGravity(Gravity.CENTER_VERTICAL);
            rowView.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(12), AndroidUtilities.dp(14), AndroidUtilities.dp(12));
            rowView.setBackground(Theme.createRoundRectDrawable(
                    AndroidUtilities.dp(12),
                    Theme.multAlpha(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider), 0.06f)
            ));

            TextView labelTv = new TextView(context);
            labelTv.setText(row.label);
            labelTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            labelTv.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
            rowView.addView(labelTv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            TextView valTv = new TextView(context);
            valTv.setText(row.value);
            valTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            valTv.setTypeface(AndroidUtilities.bold());
            valTv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
            rowView.addView(valTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 12, 0, 0, 0));

            rowView.setOnClickListener(v -> {
                AndroidUtilities.addToClipboard(row.value);
                Toast.makeText(context, LocaleController.getString(R.string.OEConverterCopied), Toast.LENGTH_SHORT).show();
            });
            listLayout.addView(rowView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        }

        container.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        if (!TextUtils.isEmpty(footerNote)) {
            TextView noteView = new TextView(context);
            noteView.setText(footerNote);
            noteView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            noteView.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
            container.addView(noteView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 4));
        }

        TextView closeBtn = new TextView(context);
        closeBtn.setText(LocaleController.getString(R.string.Close));
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        closeBtn.setTypeface(AndroidUtilities.bold());
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider));
        closeBtn.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(4));

        builder.setCustomView(container);
        BottomSheet sheet = builder.create();
        closeBtn.setOnClickListener(v -> sheet.dismiss());
        container.addView(closeBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        sheet.show();
    }

    private static void buildUnitRows(double value, String unit, List<ConversionRow> out) {
        switch (unit) {
            case "km":
                out.add(new ConversionRow("mi", fmt(value * 0.621371) + " mi"));
                out.add(new ConversionRow("m", fmt(value * 1000.0) + " m"));
                out.add(new ConversionRow("ft", fmt(value * 3280.84) + " ft"));
                break;
            case "mi":
                out.add(new ConversionRow("km", fmt(value * 1.609344) + " km"));
                out.add(new ConversionRow("m", fmt(value * 1609.344) + " m"));
                out.add(new ConversionRow("ft", fmt(value * 5280.0) + " ft"));
                break;
            case "m":
                out.add(new ConversionRow("ft", fmt(value * 3.28084) + " ft"));
                out.add(new ConversionRow("in", fmt(value * 39.3701) + " in"));
                out.add(new ConversionRow("km", fmt(value / 1000.0) + " km"));
                break;
            case "ft":
                out.add(new ConversionRow("m", fmt(value * 0.3048) + " m"));
                out.add(new ConversionRow("cm", fmt(value * 30.48) + " cm"));
                out.add(new ConversionRow("in", fmt(value * 12.0) + " in"));
                break;
            case "cm":
                out.add(new ConversionRow("in", fmt(value / 2.54) + " in"));
                out.add(new ConversionRow("m", fmt(value / 100.0) + " m"));
                out.add(new ConversionRow("ft", fmt(value / 30.48) + " ft"));
                break;
            case "mm":
                out.add(new ConversionRow("in", fmt(value / 25.4) + " in"));
                out.add(new ConversionRow("cm", fmt(value / 10.0) + " cm"));
                break;
            case "in":
                out.add(new ConversionRow("cm", fmt(value * 2.54) + " cm"));
                out.add(new ConversionRow("mm", fmt(value * 25.4) + " mm"));
                out.add(new ConversionRow("ft", fmt(value / 12.0) + " ft"));
                break;
            case "kg":
                out.add(new ConversionRow("lb", fmt(value * 2.2046226) + " lb"));
                out.add(new ConversionRow("oz", fmt(value * 35.27396) + " oz"));
                out.add(new ConversionRow("g", fmt(value * 1000.0) + " g"));
                break;
            case "g":
                out.add(new ConversionRow("oz", fmt(value * 0.03527396) + " oz"));
                out.add(new ConversionRow("kg", fmt(value / 1000.0) + " kg"));
                out.add(new ConversionRow("lb", fmt(value * 0.00220462) + " lb"));
                break;
            case "lb":
                out.add(new ConversionRow("kg", fmt(value * 0.45359237) + " kg"));
                out.add(new ConversionRow("g", fmt(value * 453.59237) + " g"));
                out.add(new ConversionRow("oz", fmt(value * 16.0) + " oz"));
                break;
            case "oz":
                out.add(new ConversionRow("g", fmt(value * 28.34952) + " g"));
                out.add(new ConversionRow("kg", fmt(value * 0.02834952) + " kg"));
                out.add(new ConversionRow("lb", fmt(value / 16.0) + " lb"));
                break;
            case "c":
                out.add(new ConversionRow("°F", fmt(value * 9.0 / 5.0 + 32.0) + " °F"));
                out.add(new ConversionRow("K", fmt(value + 273.15) + " K"));
                break;
            case "f":
                double c = (value - 32.0) * 5.0 / 9.0;
                out.add(new ConversionRow("°C", fmt(c) + " °C"));
                out.add(new ConversionRow("K", fmt(c + 273.15) + " K"));
                break;
            case "k":
                double ck = value - 273.15;
                out.add(new ConversionRow("°C", fmt(ck) + " °C"));
                out.add(new ConversionRow("°F", fmt(ck * 9.0 / 5.0 + 32.0) + " °F"));
                break;
            case "l":
                out.add(new ConversionRow("US gal", fmt(value * 0.264172) + " gal"));
                out.add(new ConversionRow("fl oz", fmt(value * 33.814) + " fl oz"));
                break;
            case "gal":
                out.add(new ConversionRow("L", fmt(value * 3.78541) + " L"));
                out.add(new ConversionRow("fl oz", fmt(value * 128.0) + " fl oz"));
                break;
            case "kmh":
                out.add(new ConversionRow("mph", fmt(value * 0.621371) + " mph"));
                out.add(new ConversionRow("m/s", fmt(value / 3.6) + " m/s"));
                break;
            case "mph":
                out.add(new ConversionRow("km/h", fmt(value * 1.609344) + " km/h"));
                out.add(new ConversionRow("m/s", fmt(value * 0.44704) + " m/s"));
                break;
            default:
                break;
        }
    }

    private static void buildTimeRows(int hour, int minute, String srcTzId, String srcLabel, int messageDate, List<ConversionRow> out) {
        TimeZone srcTz = TimeZone.getTimeZone(srcTzId);
        TimeZone localTz = TimeZone.getDefault();
        long baseMillis = messageDate > 0 ? messageDate * 1000L : System.currentTimeMillis();

        Calendar srcCal = Calendar.getInstance(srcTz);
        srcCal.setTimeInMillis(baseMillis);
        srcCal.set(Calendar.HOUR_OF_DAY, hour);
        srcCal.set(Calendar.MINUTE, minute);
        srcCal.set(Calendar.SECOND, 0);
        srcCal.set(Calendar.MILLISECOND, 0);

        Date instant = srcCal.getTime();
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.US);

        timeFmt.setTimeZone(localTz);
        Calendar localCal = Calendar.getInstance(localTz);
        localCal.setTime(instant);
        int dayDiff = localCal.get(Calendar.DAY_OF_YEAR) - srcCal.get(Calendar.DAY_OF_YEAR);
        if (localCal.get(Calendar.YEAR) > srcCal.get(Calendar.YEAR)) {
            dayDiff = 1;
        } else if (localCal.get(Calendar.YEAR) < srcCal.get(Calendar.YEAR)) {
            dayDiff = -1;
        }
        String daySuffix = dayDiff > 0 ? " (+1d)" : (dayDiff < 0 ? " (-1d)" : "");
        String localShort = localTz.getDisplayName(localTz.inDaylightTime(instant), TimeZone.SHORT, Locale.getDefault());
        out.add(new ConversionRow(
                LocaleController.getString(R.string.OEConverterLocalTime),
                timeFmt.format(instant) + " " + localShort + daySuffix
        ));

        TimeZone utcTz = TimeZone.getTimeZone("UTC");
        if (!"UTC".equals(srcLabel)) {
            timeFmt.setTimeZone(utcTz);
            out.add(new ConversionRow("UTC", timeFmt.format(instant) + " UTC"));
        }
    }

    private static void buildCurrencyRows(double amount, String srcCode, List<ConversionRow> out) {
        Double srcRate = USD_RATES.get(srcCode);
        if (srcRate == null || srcRate <= 0) {
            return;
        }
        double inUsd = amount / srcRate;
        for (String target : PREFERRED_TARGETS) {
            if (target.equals(srcCode)) {
                continue;
            }
            Double rate = USD_RATES.get(target);
            if (rate != null) {
                out.add(new ConversionRow(target, fmtCurrency(inUsd * rate, target)));
            }
        }
    }
}
