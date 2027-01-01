package tw.nekomimi.nekogram.helpers;

import android.text.TextUtils;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.Cells.UserInfoCell;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Date;

public class ProfileDateHelper {
    private static final String JSON_FILE = "id_date.json";
    private static final ArrayList<ProfileDateData> profileDateDataList = new ArrayList<>();

    private static synchronized void loadData() {
        if (!profileDateDataList.isEmpty()) {
            return;
        }
        try {
            InputStream in = ApplicationLoader.applicationContext.getAssets().open(JSON_FILE);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buffer = new byte[10240];
            int c;
            while ((c = in.read(buffer)) != -1) {
                bos.write(buffer, 0, c);
            }
            bos.close();
            in.close();
            String json = bos.toString("UTF-8");
            JSONObject object = new JSONObject(json);
            JSONArray data = object.getJSONArray("data");
            profileDateDataList.clear();
            for (int i = 0; i < data.length(); i++) {
                JSONObject o = data.getJSONObject(i);
                profileDateDataList.add(new ProfileDateData(o.getLong("id"), o.getLong("date")));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static String getUserTime(String prefix, long date) {
        String st = LocaleController.formatString(
                R.string.formatDateAtTime,
                LocaleController.getInstance().getFormatterYear().format(new Date(date)),
                LocaleController.getInstance().getFormatterDay().format(new Date(date))
        );
        return prefix + " " + st;
    }

    public static String getUserTime(Long userId) {
        return getUserTime(userId, null);
    }

    public static String getUserTime(Long userId, @Nullable TLGen_UserFull userInfo) {
        if (userInfo != null && userInfo.settings != null && !TextUtils.isEmpty(userInfo.settings.registration_month)) {
            try {
                String formatted = UserInfoCell.displayDate(userInfo.settings.registration_month);
                if (!TextUtils.isEmpty(formatted)) {
                    return formatted;
                }
            } catch (Exception ignore) {
            }
        }
        if (userId == null) {
            return "unknown";
        }
        if (profileDateDataList.isEmpty()) {
            loadData();
        }
        int size = profileDateDataList.size();
        if (size == 0) {
            return "unknown";
        }
        ProfileDateData first = profileDateDataList.get(0);
        if (userId <= first.id()) {
            return getUserTime("<", first.date() * 1000L);
        }
        ProfileDateData last = profileDateDataList.get(size - 1);
        if (userId >= last.id()) {
            return getUserTime(">", last.date() * 1000L);
        }
        // Binary search for the bracketing interval [lo, lo + 1]
        int lo = 0;
        int hi = size - 1;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (profileDateDataList.get(mid).id() <= userId) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        ProfileDateData data1 = profileDateDataList.get(lo);
        ProfileDateData data2 = profileDateDataList.get(hi);
        long idx = userId - data1.id();
        long idxRange = Math.max(1L, data2.id() - data1.id());
        double t = (double) idx / idxRange;
        double dateMs = (data1.date() + t * (data2.date() - data1.date())) * 1000.0;
        return getUserTime("~", Math.round(dateMs));
    }

    public record ProfileDateData(long id, long date) {
    }
}
