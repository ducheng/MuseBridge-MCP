package local.muse.bridge;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Apple / iOS 18 Vibrant Rounded Style UI (v2.2)
 * - 大圆角卡片 (22-26dp) + Apple 高饱和色彩体系
 * - 5 层防杀后台（Foreground + WakeLock + WifiLock + 25s Alarm 心跳 + ColorOS 自启动直达）
 */
public class Main extends Activity {

    // Apple iOS 18 Vibrant System Palette
    static final int BG_GROUPED   = 0xFFF2F2F7;
    static final int SURFACE      = 0xFFFFFFFF;
    static final int FIELD_BG     = 0xFFEFEFF4;
    static final int HAIRLINE     = 0xFFE5E5EA;
    static final int LABEL        = 0xFF1C1C1E;
    static final int LABEL_SUB    = 0xFF636366;
    static final int LABEL_MUTED  = 0xFF8E8E93;

    static final int IOS_BLUE     = 0xFF007AFF;
    static final int IOS_INDIGO   = 0xFF5856D6;
    static final int IOS_PURPLE   = 0xFFAF52DE;
    static final int IOS_PINK     = 0xFFFF2D55;
    static final int IOS_RED      = 0xFFFF3B30;
    static final int IOS_ORANGE   = 0xFFFF9500;
    static final int IOS_GREEN    = 0xFF34C759;
    static final int IOS_MINT     = 0xFF00C7BE;
    static final int IOS_CYAN     = 0xFF32ADE6;

    static final int[] AVATAR_COLORS = {
            IOS_BLUE, IOS_INDIGO, IOS_PINK, IOS_ORANGE, IOS_GREEN, IOS_PURPLE, IOS_MINT, IOS_CYAN
    };

    static class AppEntry {
        final String pkg, label;
        AppEntry(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<AppEntry> allApps = new ArrayList<>();
    private String searchQuery = "";

    private LinearLayout heroCard, appListContainer, advPanel;
    private TextView tvHeroPill, tvHeroTitle, tvHeroSub, tvHeroMetric;
    private TextView tvTileA11y, tvTileNotif, tvTileBatt, tvTileOplus;
    private TextView tvAppCount, tvLogBody;
    private Button btnPrimary;
    private EditText etWsUrl, etKey;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshState();
            h.postDelayed(this, 800);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG_GROUPED);
        getWindow().setNavigationBarColor(BG_GROUPED);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        Pilot.loadSavedApps(this);
        loadSafeApps();
        setContentView(buildUi());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
        }
        // 打开 App 自动触发一次静默健康检查，确保永远不会假在线
        if (Pilot.wantConnected(this) && Pilot.live != null) {
            Pilot.live.heartbeatCheck("打开App自检");
        }
        refreshState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Pilot.live != null) Pilot.live.setMainForeground(true);
        if (Pilot.wantConnected(this) && Pilot.live != null && !Pilot.live.connected) {
            Pilot.live.heartbeatCheck("回到前台重连");
        }
        refreshState();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        h.removeCallbacks(tick);
        if (Pilot.live != null) Pilot.live.setMainForeground(false);
        super.onPause();
    }

    private void loadSafeApps() {
        allApps.clear();
        PackageManager pm = getPackageManager();
        List<ResolveInfo> list = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Set<String> seen = new HashSet<>();
        for (ResolveInfo r : list) {
            String pkg = r.activityInfo.packageName;
            if (!seen.add(pkg) || pkg.equals(getPackageName())) continue;
            if (pkg.matches("(?i).*(bank|wallet|pay|alipay|finance|wechat|tencent\\.mm|authenticator|password|keychain|settings|permissioncontroller|packageinstaller|systemui|launcher|muse|securitycenter|stock|broker|messaging|contacts).*"))
                continue;
            String label = r.loadLabel(pm).toString();
            if (label.matches(".*(银行|证券|支付|钱包|理财|交易|密码|安全中心).*")) continue;
            allApps.add(new AppEntry(pkg, label));
        }
        Collections.sort(allApps, (a, b) -> {
            boolean ca = Pilot.apps.containsKey(a.pkg), cb = Pilot.apps.containsKey(b.pkg);
            if (ca != cb) return ca ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        if (Pilot.apps.isEmpty()) {
            for (AppEntry e : allApps) {
                if (e.label.contains("时钟") || e.pkg.contains("deskclock") || e.pkg.contains("alarmclock")) {
                    Pilot.apps.put(e.pkg, e.label);
                    Pilot.saveApps(this);
                    break;
                }
            }
        }
    }

    private View buildUi() {
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(BG_GROUPED);
        sc.setFitsSystemWindows(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(46));
        sc.addView(root);

        // Apple Large Navigation Header
        LinearLayout topBar = row(root);
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvBrand = label(titleCol, "Muse 助手", 28, LABEL, true);
        tvBrand.setPadding(0, 0, 0, dp(2));
        label(titleCol, "Cloudflare MCP · 五重防杀永驻 · v2.2", 12.5f, LABEL_SUB, false);
        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView tvKeyChip = new TextView(this);
        tvKeyChip.setText("🔑 已内置");
        tvKeyChip.setTextColor(Color.WHITE);
        tvKeyChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvKeyChip.setTypeface(null, Typeface.BOLD);
        tvKeyChip.setBackground(gradBg(IOS_BLUE, IOS_INDIGO, 16));
        tvKeyChip.setPadding(dp(11), dp(6), dp(11), dp(6));
        topBar.addView(tvKeyChip);

        // 1. Vibrant Apple Gradient Hero Card
        heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setPadding(dp(20), dp(18), dp(20), dp(18));
        heroCard.setElevation(dp(6));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, -2);
        heroLp.topMargin = dp(14);
        root.addView(heroCard, heroLp);

        LinearLayout heroTop = row(heroCard);
        tvHeroPill = new TextView(this);
        tvHeroPill.setTextColor(Color.WHITE);
        tvHeroPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvHeroPill.setTypeface(null, Typeface.BOLD);
        tvHeroPill.setBackground(roundBg(0x38FFFFFF, 14));
        tvHeroPill.setPadding(dp(10), dp(4), dp(10), dp(4));
        heroTop.addView(tvHeroPill);

        View spacer = new View(this);
        heroTop.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        tvHeroMetric = new TextView(this);
        tvHeroMetric.setTextColor(0xEEFFFFFF);
        tvHeroMetric.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvHeroMetric.setTypeface(null, Typeface.BOLD);
        heroTop.addView(tvHeroMetric);

        tvHeroTitle = label(heroCard, "准备就绪", 23, Color.WHITE, true);
        tvHeroTitle.setPadding(0, dp(10), 0, dp(4));

        tvHeroSub = label(heroCard, "", 12.5f, 0xE6FFFFFF, false);
        tvHeroSub.setPadding(0, 0, 0, dp(14));

        btnPrimary = new Button(this);
        btnPrimary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        btnPrimary.setTypeface(null, Typeface.BOLD);
        btnPrimary.setAllCaps(false);
        btnPrimary.setElevation(dp(2));
        btnPrimary.setOnClickListener(v -> toggleConnect());
        heroCard.addView(btnPrimary, new LinearLayout.LayoutParams(-1, dp(48)));

        // 2. Apple Control-Center 2x2 Vibrant Anti-Kill Tiles
        label(root, "防杀后台与权限中心（点击直达）", 13.5f, LABEL_SUB, true).setPadding(dp(4), dp(18), 0, dp(8));

        LinearLayout gridRow1 = row(root);
        tvTileA11y = makeVibrantTile(gridRow1, "♿", "无障碍服务", "检测中", IOS_BLUE,
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)), dp(10));
        tvTileNotif = makeVibrantTile(gridRow1, "🔔", "常驻通知栏", "检测中", IOS_INDIGO,
                v -> openNotifSettings(), 0);

        LinearLayout gridRow2 = row(root);
        ((LinearLayout.LayoutParams) gridRow2.getLayoutParams()).topMargin = dp(10);
        tvTileBatt = makeVibrantTile(gridRow2, "🔋", "电池白名单", "检测中", IOS_GREEN,
                v -> requestIgnoreBattery(), dp(10));
        tvTileOplus = makeVibrantTile(gridRow2, "🛡", "一加防杀后台", "自启动/完全后台", IOS_PINK,
                v -> openColorOsKeepAlive(), 0);

        // Quick Floating HUD Toggle Card
        LinearLayout hudCard = appleCard(root);
        LinearLayout hudRow = row(hudCard);
        LinearLayout hudCol = new LinearLayout(this);
        hudCol.setOrientation(LinearLayout.VERTICAL);
        label(hudCol, "顶部灵动「AI 思考窗」", 15, LABEL, true);
        label(hudCol, "实时展示 Muse 每一步思考、点击光环与停止键", 12, LABEL_MUTED, false);
        hudRow.addView(hudCol, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch swFloat = new Switch(this);
        swFloat.setChecked(Pilot.showFloatPill(this));
        swFloat.setOnCheckedChangeListener((v, on) -> Pilot.setShowFloatPill(this, on));
        hudRow.addView(swFloat);

        // 3. Allowed Apps Card
        LinearLayout appCard = appleCard(root);
        LinearLayout appHead = row(appCard);
        TextView tvAppTitle = new TextView(this);
        tvAppTitle.setText("已授权应用");
        tvAppTitle.setTextColor(LABEL);
        tvAppTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvAppTitle.setTypeface(null, Typeface.BOLD);
        appHead.addView(tvAppTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        tvAppCount = new TextView(this);
        tvAppCount.setTextColor(Color.WHITE);
        tvAppCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvAppCount.setTypeface(null, Typeface.BOLD);
        tvAppCount.setBackground(roundBg(IOS_BLUE, 12));
        tvAppCount.setPadding(dp(10), dp(3), dp(10), dp(3));
        appHead.addView(tvAppCount);

        label(appCard, "银行 / 支付 / 微信 / 密码类已自动隔离，勾选后永久记忆。", 12, LABEL_MUTED, false);

        EditText etSearch = new EditText(this);
        etSearch.setHint("🔍 搜索应用名称或包名");
        etSearch.setHintTextColor(LABEL_MUTED);
        etSearch.setTextColor(LABEL);
        etSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        etSearch.setSingleLine(true);
        etSearch.setBackground(roundBg(FIELD_BG, 14));
        etSearch.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(10);
        appCard.addView(etSearch, slp);
        etSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                searchQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                rebuildAppList();
            }
            public void afterTextChanged(Editable s) {}
        });

        LinearLayout quickRow = row(appCard);
        quickRow.setPadding(0, dp(10), 0, dp(4));
        Button btnCommon = makePillBtn("常用工具", IOS_INDIGO);
        btnCommon.setOnClickListener(v -> {
            for (AppEntry e : allApps) {
                String s = (e.label + " " + e.pkg).toLowerCase(Locale.ROOT);
                if (s.contains("时钟") || s.contains("clock") || s.contains("日历") || s.contains("calendar")
                        || s.contains("计算器") || s.contains("calc") || s.contains("天气") || s.contains("weather")
                        || s.contains("便签") || s.contains("note") || s.contains("地图") || s.contains("map")
                        || s.contains("音乐") || s.contains("music") || s.contains("抖音") || s.contains("小红书")
                        || s.contains("美团") || s.contains("高德") || s.contains("淘宝") || s.contains("京东")) {
                    Pilot.apps.put(e.pkg, e.label);
                }
            }
            Pilot.saveApps(this);
            rebuildAppList();
            refreshState();
        });
        quickRow.addView(btnCommon, weighted(1f, dp(7)));

        Button btnAll = makePillBtn("全选安全", IOS_BLUE);
        btnAll.setOnClickListener(v -> {
            for (AppEntry e : allApps) Pilot.apps.put(e.pkg, e.label);
            Pilot.saveApps(this);
            rebuildAppList();
            refreshState();
        });
        quickRow.addView(btnAll, weighted(1f, dp(7)));

        Button btnClear = makePillBtn("清空", IOS_PINK);
        btnClear.setOnClickListener(v -> {
            Pilot.apps.clear();
            Pilot.saveApps(this);
            rebuildAppList();
            refreshState();
        });
        quickRow.addView(btnClear, weighted(0.68f, 0));

        appListContainer = new LinearLayout(this);
        appListContainer.setOrientation(LinearLayout.VERTICAL);
        appCard.addView(appListContainer);
        rebuildAppList();

        // 4. Live Thought & Activity Card
        LinearLayout logCard = appleCard(root);
        label(logCard, "🧠 实时思考与连接日志", 16, LABEL, true);
        tvLogBody = label(logCard, "等待连接…", 12, LABEL_SUB, false);
        tvLogBody.setLineSpacing(dp(4), 1.05f);

        // 5. Collapsible Advanced Config
        LinearLayout advCard = appleCard(root);
        LinearLayout advHead = row(advCard);
        TextView tvAdv = new TextView(this);
        tvAdv.setText("高级连接设置（密钥与服务器已内置）  ▾");
        tvAdv.setTextColor(LABEL_SUB);
        tvAdv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvAdv.setTypeface(null, Typeface.BOLD);
        advHead.addView(tvAdv, new LinearLayout.LayoutParams(0, -2, 1f));

        advPanel = new LinearLayout(this);
        advPanel.setOrientation(LinearLayout.VERTICAL);
        advPanel.setVisibility(View.GONE);
        advPanel.setPadding(0, dp(10), 0, 0);
        advCard.addView(advPanel);
        advHead.setOnClickListener(v -> advPanel.setVisibility(
                advPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));

        label(advPanel, "WebSocket 地址（留空默认 默认服务器直连）", 12, LABEL_MUTED, false);
        etWsUrl = makeInput(BuiltInConfig.DEFAULT_WS_URL, Pilot.prefs(this).getString(Pilot.K_URL, ""));
        advPanel.addView(etWsUrl);

        label(advPanel, "覆盖手机密钥（留空使用内置 " + maskKey(BuiltInConfig.DEFAULT_PHONE_KEY) + "）", 12, LABEL_MUTED, false);
        etKey = makeInput("留空即使用内置 64 位密钥", Pilot.prefs(this).getString(Pilot.K_KEY, ""));
        advPanel.addView(etKey);

        Button btnSaveAdv = makePillBtn("保存配置并立即重连", IOS_BLUE);
        btnSaveAdv.setOnClickListener(v -> {
            Pilot.saveOverride(this, etWsUrl.getText().toString(), etKey.getText().toString());
            Toast.makeText(this, "已保存高级配置", Toast.LENGTH_SHORT).show();
            if (Pilot.live != null && Pilot.live.isRunning()) Pilot.live.connectPersistent();
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, dp(40));
        sblp.topMargin = dp(8);
        advPanel.addView(btnSaveAdv, sblp);

        return sc;
    }

    private TextView makeVibrantTile(LinearLayout parent, String icon, String title, String sub, int accentColor, View.OnClickListener fn, int rightMargin) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(roundStrokeBg(SURFACE, HAIRLINE, 20));
        tile.setElevation(dp(2));
        tile.setPadding(dp(14), dp(12), dp(14), dp(12));
        tile.setOnClickListener(fn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.rightMargin = rightMargin;

        LinearLayout head = row(tile);
        TextView tvIc = new TextView(this);
        tvIc.setText(icon);
        tvIc.setGravity(Gravity.CENTER);
        tvIc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvIc.setBackground(roundBg(accentColor, 12));
        head.addView(tvIc, new LinearLayout.LayoutParams(dp(32), dp(32)));

        TextView tvSub = new TextView(this);
        tvSub.setText(sub);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvSub.setTypeface(null, Typeface.BOLD);
        tvSub.setGravity(Gravity.END);
        tvSub.setTextColor(accentColor);
        head.addView(tvSub, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView tvT = label(tile, title, 14, LABEL, true);
        tvT.setPadding(0, dp(8), 0, 0);

        parent.addView(tile, lp);
        return tvSub;
    }

    private void rebuildAppList() {
        appListContainer.removeAllViews();
        int shown = 0;
        for (AppEntry e : allApps) {
            if (!searchQuery.isEmpty()
                    && !e.label.toLowerCase(Locale.ROOT).contains(searchQuery)
                    && !e.pkg.toLowerCase(Locale.ROOT).contains(searchQuery)) continue;
            shown++;
            boolean checked = Pilot.apps.containsKey(e.pkg);

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setBackground(roundStrokeBg(checked ? 0xFFF0FDF4 : FIELD_BG, checked ? IOS_GREEN : 0x00000000, 16));
            item.setPadding(dp(11), dp(9), dp(12), dp(9));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(7);

            // Saturated Apple App Avatar
            int avColor = AVATAR_COLORS[Math.abs(e.pkg.hashCode()) % AVATAR_COLORS.length];
            TextView av = new TextView(this);
            av.setText(e.label.isEmpty() ? "A" : e.label.substring(0, 1));
            av.setTextColor(Color.WHITE);
            av.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            av.setTypeface(null, Typeface.BOLD);
            av.setGravity(Gravity.CENTER);
            av.setBackground(roundBg(avColor, 12));
            item.addView(av, new LinearLayout.LayoutParams(dp(36), dp(36)));

            LinearLayout txtCol = new LinearLayout(this);
            txtCol.setOrientation(LinearLayout.VERTICAL);
            txtCol.setPadding(dp(11), 0, dp(8), 0);
            TextView t1 = new TextView(this);
            t1.setText(e.label);
            t1.setTextColor(LABEL);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            t1.setTypeface(null, Typeface.BOLD);
            txtCol.addView(t1);
            TextView t2 = new TextView(this);
            t2.setText(e.pkg);
            t2.setTextColor(LABEL_MUTED);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            txtCol.addView(t2);
            item.addView(txtCol, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView badge = new TextView(this);
            badge.setText(checked ? "✓ 已授权" : "选择");
            badge.setTextColor(checked ? Color.WHITE : LABEL_SUB);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setBackground(roundBg(checked ? IOS_GREEN : 0xFFE2E2E8, 13));
            badge.setPadding(dp(10), dp(5), dp(10), dp(5));
            item.addView(badge);

            item.setOnClickListener(v -> {
                boolean now = !Pilot.apps.containsKey(e.pkg);
                if (now) Pilot.apps.put(e.pkg, e.label);
                else Pilot.apps.remove(e.pkg);
                Pilot.saveApps(this);
                rebuildAppList();
                refreshState();
            });
            appListContainer.addView(item, lp);
        }
        if (shown == 0) {
            label(appListContainer, "没有找到匹配的应用", 13, LABEL_MUTED, false);
        }
    }

    private void toggleConnect() {
        Pilot p = Pilot.live;
        if (p == null) {
            Toast.makeText(this, "请先开启「Muse 单机助手」无障碍服务", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        if (p.isRunning()) {
            p.userStop("已手动断开连接");
        } else {
            if (Pilot.apps.isEmpty()) {
                Toast.makeText(this, "请至少选择一个允许操作的应用", Toast.LENGTH_SHORT).show();
                return;
            }
            p.connectPersistent();
        }
        refreshState();
    }

    private void refreshState() {
        Pilot p = Pilot.live;
        boolean a11yOk = p != null;
        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean notifOk = nm != null && nm.areNotificationsEnabled();
        PowerManager pm = getSystemService(PowerManager.class);
        boolean battOk = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());

        tvTileA11y.setText(a11yOk ? "✓ 已开启" : "去开启 ›");
        tvTileA11y.setTextColor(a11yOk ? IOS_GREEN : IOS_ORANGE);
        tvTileNotif.setText(notifOk ? "✓ 已开启" : "去开启 ›");
        tvTileNotif.setTextColor(notifOk ? IOS_GREEN : IOS_ORANGE);
        tvTileBatt.setText(battOk ? "✓ 已加白" : "去开启 ›");
        tvTileBatt.setTextColor(battOk ? IOS_GREEN : IOS_ORANGE);
        tvTileOplus.setText("一键设置 ›");
        tvTileOplus.setTextColor(IOS_PINK);

        tvAppCount.setText(Pilot.apps.size() + " 个已授权");

        if (!a11yOk) {
            heroCard.setBackground(gradBg(IOS_ORANGE, IOS_PINK, 26));
            tvHeroPill.setText("● 需开启无障碍");
            tvHeroMetric.setText("Step 1/2");
            tvHeroTitle.setText("先开启无障碍权限");
            tvHeroSub.setText("开启后自动接管后台五重保活，息屏不断线、切网秒重连");
            btnPrimary.setText("前往开启无障碍服务");
            btnPrimary.setBackground(roundBg(Color.WHITE, 16));
            btnPrimary.setTextColor(IOS_PINK);
        } else if (p.connected) {
            heroCard.setBackground(gradBg(IOS_GREEN, IOS_MINT, 26));
            tvHeroPill.setText("● 永驻在线");
            long sec = p.connectedSince > 0 ? Math.max(0, (System.currentTimeMillis() - p.connectedSince) / 1000) : 0;
            tvHeroMetric.setText(String.format(Locale.CHINA, "%02d:%02d · %d 项能力", sec / 60, sec % 60, p.toolCount));
            tvHeroTitle.setText("Muse 已稳定连接");
            tvHeroSub.setText("WakeLock + WiFiLock + 25s 定时心跳保活中 · 重连 " + p.reconnectCount + " 次");
            btnPrimary.setText("断开当前连接");
            btnPrimary.setBackground(roundBg(Color.WHITE, 16));
            btnPrimary.setTextColor(IOS_RED);
        } else if (p.isRunning()) {
            heroCard.setBackground(gradBg(IOS_BLUE, IOS_INDIGO, 26));
            tvHeroPill.setText("● 自动保活重连");
            tvHeroMetric.setText("重连 #" + p.reconnectCount);
            tvHeroTitle.setText(p.status);
            tvHeroSub.setText("无需手动重点，系统每 25 秒和亮屏时会自动拉回连接");
            btnPrimary.setText("停止重连");
            btnPrimary.setBackground(roundBg(Color.WHITE, 16));
            btnPrimary.setTextColor(IOS_RED);
        } else {
            heroCard.setBackground(gradBg(IOS_BLUE, IOS_CYAN, 26));
            tvHeroPill.setText("● 准备就绪");
            tvHeroMetric.setText("密钥已内置");
            tvHeroTitle.setText("一键启动后台永驻");
            tvHeroSub.setText("已内置手机密钥，开启后锁屏/切后台自动保活不掉线");
            btnPrimary.setText("启动后台永驻连接");
            btnPrimary.setBackground(roundBg(Color.WHITE, 16));
            btnPrimary.setTextColor(IOS_BLUE);
        }

        List<String> ls = Pilot.snapshotLogs();
        if (ls.isEmpty()) {
            tvLogBody.setText("启动连接后，Muse 的思考过程和每一次点击/输入轨迹都会实时显示在这里。");
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(8, ls.size()); i++) {
                if (i > 0) sb.append("\n");
                sb.append(ls.get(i));
            }
            tvLogBody.setText(sb.toString());
        }
    }

    private void openNotifSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private void requestIgnoreBattery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception ignored) {}
        }
    }

    // 针对一加 / ColorOS 15 实测可用的防杀后台入口
    private void openColorOsKeepAlive() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("一加防杀后台（做完这 3 步稳如泰山）")
                .setMessage("① 点下方「应用耗电设置」→ 耗电管理 → 打开「允许完全后台行为」与「允许自启动」\n\n"
                        + "② 上滑进入多任务界面，点「Muse 助手」卡片右上角三点 → 选择「锁定 🔒」\n\n"
                        + "③ 如手机开了 Clash，建议在分应用代理里让「Muse 单机助手」直连（不走代理绕路）")
                .setPositiveButton("打开应用耗电设置", (d, w) -> {
                    try {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } catch (Exception ignored) {}
                })
                .setNeutralButton("一加自启动列表", (d, w) -> {
                    String[][] targets = {
                            {"com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity"},
                            {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerConsumptionActivity"}
                    };
                    for (String[] t : targets) {
                        try {
                            startActivity(new Intent().setComponent(new ComponentName(t[0], t[1])));
                            return;
                        } catch (Exception ignored) {}
                    }
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {}
                })
                .setNegativeButton("知道了", null)
                .show();
    }

    private static String maskKey(String k) {
        if (k == null || k.length() < 12) return "未配置";
        return k.substring(0, 6) + "…" + k.substring(k.length() - 4);
    }

    private LinearLayout appleCard(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(roundStrokeBg(SURFACE, HAIRLINE, 22));
        c.setElevation(dp(2));
        c.setPadding(dp(16), dp(15), dp(16), dp(15));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        parent.addView(c, lp);
        return c;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    private TextView label(LinearLayout parent, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTypeface(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
        tv.setPadding(0, dp(3), 0, dp(2));
        parent.addView(tv);
        return tv;
    }

    private Button makePillBtn(String s, int bg) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(dp(36));
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setBackground(roundBg(bg, 14));
        return b;
    }

    private EditText makeInput(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setHintTextColor(LABEL_MUTED);
        et.setTextColor(LABEL);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        et.setSingleLine(true);
        et.setBackground(roundBg(FIELD_BG, 12));
        et.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(8);
        et.setLayoutParams(lp);
        return et;
    }

    private LinearLayout.LayoutParams weighted(float w, int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), w);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private GradientDrawable roundBg(int color, int r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(r));
        return d;
    }

    private GradientDrawable roundStrokeBg(int fill, int stroke, int r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(r));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private GradientDrawable gradBg(int c1, int c2, int r) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        d.setCornerRadius(dp(r));
        return d;
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
}
