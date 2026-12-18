package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;

public class LauncherSettingsActivity extends Activity {

    private File cfgDir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        cfgDir = Config.dir(this);
        Config cfg = Config.load(this);

        TextView btnSys = findViewById(R.id.btnSystemSettings);
        btnSys.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));

        LinearLayout content = findViewById(R.id.settingsContent);

        // ── Icons ──────────────────────────────────────────────────────────
        addSection(content, "Icons");
        addIconPackPicker(content, cfg.iconPack);

        // ── Wallpaper ──────────────────────────────────────────────────────
        addSection(content, "Wallpaper");
        LinearLayout[] wallpaperInfoRowRef = {null};
        LinearLayout[] aerialSceneRowRef = {null};
        LinearLayout[] onlineToggleRowRef = {null};
        LinearLayout[] onlineCollectionRowRef = {null};
        addToggle(content, "Aerial Views Video Wallpaper",
                "Use AerialViews app as animated background",
                cfg.aerialWallpaper,
                v -> {
                    Config.save(cfgDir, "aerial_wallpaper", v);
                    setRowEnabled(wallpaperInfoRowRef[0], !v);
                    setRowEnabled(aerialSceneRowRef[0], v);
                    setRowEnabled(onlineToggleRowRef[0], !v);
                    setRowEnabled(onlineCollectionRowRef[0], !v && cfg.wallpaperOnline);
                });
        aerialSceneRowRef[0] = addAerialScenePicker(content, cfg.aerialScenes);

        onlineToggleRowRef[0] = addToggle(content, "Online Wallpapers (Unsplash 4K)",
                "Download curated 4K photos from the selected collection",
                cfg.wallpaperOnline,
                v -> {
                    Config.save(cfgDir, "wallpaper_online", v);
                    setRowEnabled(onlineCollectionRowRef[0], v);
                });
        onlineCollectionRowRef[0] = addWallpaperCollectionPicker(content, cfg.wallpaperCategory);
        addWallpaperRotationPicker(content, cfg.wallpaperIntervalMs);
        wallpaperInfoRowRef[0] = addToggle(content, "Show Wallpaper Info",
                "Show location and description when the wallpaper changes",
                cfg.showWallpaperInfo,
                v -> Config.save(cfgDir, "show_wallpaper_info", v));

        // Apply initial enabled/disabled state based on current settings
        setRowEnabled(wallpaperInfoRowRef[0], !cfg.aerialWallpaper);
        setRowEnabled(aerialSceneRowRef[0], cfg.aerialWallpaper);
        setRowEnabled(onlineToggleRowRef[0], !cfg.aerialWallpaper);
        setRowEnabled(onlineCollectionRowRef[0], !cfg.aerialWallpaper && cfg.wallpaperOnline);

        // ── Sleep Timer ────────────────────────────────────────────────────
        addSection(content, "Sleep Timer");
        addListSetting(content, "Default Sleep Timer",
                new String[]{"Off", "15 min", "30 min", "60 min", "2 hours"},
                new int[]{0, 15, 30, 60, 120},
                cfg.sleepTimerMinutes,
                v -> Config.save(cfgDir, "sleep_timer_minutes", v));

        // ── Home Assistant ─────────────────────────────────────────────────
        addHaSection(content);

        // ── Pointer (the touchpad in Home Assistant) ───────────────────────
        addSection(content, "Pointer");
        PointerSettings ps = PointerSettings.from(Config.read(new File(cfgDir, Config.FILE_NAME)));
        addSeekBar(content, "Pointer speed (%)", ps.speed, PointerSettings.SPEED_MIN, PointerSettings.SPEED_MAX,
                v -> { Config.save(cfgDir, PointerSettings.KEY_SPEED, v); HomeKeyService.pointerSettingsChanged(); });
        addSeekBar(content, "Pointer size (%)", ps.size, PointerSettings.SIZE_MIN, PointerSettings.SIZE_MAX,
                v -> { Config.save(cfgDir, PointerSettings.KEY_SIZE, v); HomeKeyService.pointerSettingsChanged(); });
        addSeekBar(content, "Pointer opacity (%)", ps.opacity, PointerSettings.OPACITY_MIN, PointerSettings.OPACITY_MAX,
                v -> { Config.save(cfgDir, PointerSettings.KEY_OPACITY, v); HomeKeyService.pointerSettingsChanged(); });

        // ── Widgets ────────────────────────────────────────────────────────
        addSection(content, "Widgets");
        addToggle(content, "Clock",
                "Show clock on the home screen",
                cfg.widgetClock,
                v -> Config.save(cfgDir, "widget_clock", v));
        addToggle(content, "Weather",
                "Show weather and air quality pill",
                cfg.widgetWeather,
                v -> Config.save(cfgDir, "widget_weather", v));
        addToggle(content, "Internet",
                "Show Wi-Fi / network pill",
                cfg.widgetInternet,
                v -> Config.save(cfgDir, "widget_internet", v));
        addToggle(content, "CPU & Memory",
                "Show CPU and memory usage indicator",
                cfg.widgetStats,
                v -> Config.save(cfgDir, "widget_stats", v));
        addToggle(content, "Waktu Solat",
                "Show prayer times table",
                cfg.widgetSolat,
                v -> Config.save(cfgDir, "widget_solat", v));
        addToggle(content, "Quran Verse",
                "Show daily Quran verse",
                cfg.widgetQuran,
                v -> Config.save(cfgDir, "widget_quran", v));
        addToggle(content, "Now Playing",
                "Show media controls when music or video is playing in the background",
                cfg.widgetNowPlaying,
                v -> Config.save(cfgDir, "widget_now_playing", v));
        addToggle(content, "Clock over apps",
                "Small clock in the top-right corner while watching anything",
                OverlayClock.enabled(Config.read(new File(cfgDir, Config.FILE_NAME))),
                v -> { Config.save(cfgDir, OverlayClock.KEY, v); HomeKeyService.overlayClockChanged(); });

        // ── Sound ──────────────────────────────────────────────────────────
        addSection(content, "Sound");
        addToggle(content, "Navigation Sound",
                "Play sound when navigating tiles",
                cfg.soundNavEnabled,
                v -> Config.save(cfgDir, "sound_nav_enabled", v));
        addToggle(content, "Selection Sound",
                "Play sound when selecting an app",
                cfg.soundSelectEnabled,
                v -> Config.save(cfgDir, "sound_select_enabled", v));
        addSeekBar(content, "Sound Volume",
                cfg.soundVolume, 0, 100,
                v -> Config.save(cfgDir, "sound_volume", v));

        // ── Location ───────────────────────────────────────────────────────
        addSection(content, "Location");
        addLocationSetting(content);

        // ── Hidden Apps ────────────────────────────────────────────────────
        addSection(content, "Hidden Apps");
        addHiddenAppsManager(content, new ArrayList<>(cfg.hiddenApps));

    }

    // ── Home Assistant ─────────────────────────────────────────────────────

    private LinearLayout haStatusRow;

    /** While this screen is open the Home Assistant status line follows the connection, once a second. */
    private final Runnable haStatusTick = new Runnable() {
        @Override public void run() {
            refreshHaStatus();
            if (haStatusRow != null) haStatusRow.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        if (haStatusRow != null) {
            haStatusRow.removeCallbacks(haStatusTick);
            haStatusRow.post(haStatusTick);
        }
    }

    @Override
    protected void onPause() {
        if (haStatusRow != null) haStatusRow.removeCallbacks(haStatusTick);
        super.onPause();
    }

    private void addHaSection(LinearLayout parent) {
        addSection(parent, "Home Assistant");
        addToggle(parent, "Link to Home Assistant",
                "Lets Home Assistant start, change and cancel the sleep timer and see its state",
                HaSettings.enabled(this),
                v -> { Config.save(cfgDir, "ha_enabled", v); haChanged(); });
        addTextSetting(parent, "Address", "For example http://homeassistant.local:8123",
                HaSettings.url(this), false,
                v -> {
                    if (!v.isEmpty() && HaAddress.toWebSocketUrl(v) == null) {
                        Toast.makeText(this, "That address is not accepted. Plain http only works for addresses on "
                                + "your home network; anything else needs https://", Toast.LENGTH_LONG).show();
                        return false;
                    }
                    Config.save(cfgDir, "ha_url", v);
                    haChanged();
                    return true;
                });
        addTextSetting(parent, "Device name", "Used when Home Assistant addresses one TV",
                HaSettings.device(this), false,
                v -> { Config.save(cfgDir, "ha_device", v); haChanged(); return true; });
        addSpeakerPicker(parent);
        addTextSetting(parent, "Access token", "Long-lived access token from your Home Assistant profile",
                HaSettings.token(this), true,
                v -> {
                    if (HaSettings.parseTokenFile(v) == null) {
                        Toast.makeText(this, "That does not look like an access token", Toast.LENGTH_LONG).show();
                        return false;
                    }
                    HaSettings.setToken(this, v);
                    haChanged();
                    return true;
                });
        haStatusRow = makeRow(parent, "Status", haStatusText());
        haStatusRow.setFocusable(false);
        haStatusRow.setClickable(false);
    }

    /** "Speakers to show": a checkbox for each media player Home Assistant knows; typing ids when it can't list them. */
    private void addSpeakerPicker(LinearLayout parent) {
        String saved = HaSettings.speakers(this);
        LinearLayout row = makeRow(parent, "Speakers to show", speakerSubtitle(
                HaSpeaker.summary(java.util.Collections.emptyList(), HaSpeaker.entities(saved))));
        row.setOnClickListener(v -> {
            List<String> current = HaSpeaker.entities(HaSettings.speakers(this));
            boolean[] answered = {false};
            Runnable giveUp = () -> {
                if (answered[0]) return;
                answered[0] = true;
                Toast.makeText(this, "Home Assistant did not send its speakers; type the ids instead",
                        Toast.LENGTH_LONG).show();
                typeSpeakerIds(row);
            };
            boolean asked = HaLink.get().listSpeakers(listed -> {
                if (answered[0] || isFinishing()) return;
                answered[0] = true;
                row.removeCallbacks(giveUp);
                if (listed.isEmpty()) {
                    Toast.makeText(this, "Home Assistant has no speakers to show", Toast.LENGTH_LONG).show();
                    return;
                }
                showSpeakerChoices(row, HaSpeaker.pickerItems(listed, current), current);
            });
            if (!asked) {
                Toast.makeText(this, "Connect to Home Assistant first to pick from a list", Toast.LENGTH_LONG).show();
                typeSpeakerIds(row);
                return;
            }
            Toast.makeText(this, "Loading speakers…", Toast.LENGTH_SHORT).show();
            row.postDelayed(giveUp, 8000);
        });
    }

    private void showSpeakerChoices(LinearLayout row, List<HaSpeaker.Choice> items, List<String> current) {
        String[] labels = new String[items.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = items.get(i).label();
        boolean[] ticked = HaSpeaker.ticked(items, current);
        new AlertDialog.Builder(this)
                .setTitle("Speakers to show")
                .setMultiChoiceItems(labels, ticked, (d, which, isChecked) -> ticked[which] = isChecked)
                .setPositiveButton("Save", (d, w) -> {
                    String ids = HaSpeaker.chosen(items, ticked);
                    if (!ids.isEmpty() && ids.split(",").length > HaSpeaker.MAX_ENTITIES) {
                        Toast.makeText(this, "Only the first " + HaSpeaker.MAX_ENTITIES + " are kept",
                                Toast.LENGTH_LONG).show();
                    }
                    List<String> kept = HaSpeaker.entities(ids);
                    Config.save(cfgDir, "ha_speakers", String.join(",", kept));
                    updateSubtitle(row, speakerSubtitle(HaSpeaker.summary(items, kept)));
                    haChanged();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The old way, for when Home Assistant can't list its speakers: type media_player ids. */
    private void typeSpeakerIds(LinearLayout row) {
        EditText et = new EditText(this);
        et.setHint("media_player.living_room_speaker");
        et.setTextColor(0xFFEEEEF5);
        et.setHintTextColor(0xFF808090);
        et.setSingleLine(true);
        et.setPadding(48, 24, 48, 24);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setText(HaSettings.speakers(this));
        new AlertDialog.Builder(this)
                .setTitle("Speakers to show")
                .setView(et)
                .setPositiveButton("Save", (d, w) -> {
                    String v = et.getText().toString().trim();
                    if (!v.isEmpty() && HaSpeaker.entities(v).isEmpty()) {
                        Toast.makeText(this, "Use ids like media_player.living_room_speaker", Toast.LENGTH_LONG).show();
                        return;
                    }
                    List<String> kept = HaSpeaker.entities(v);
                    Config.save(cfgDir, "ha_speakers", String.join(",", kept));
                    updateSubtitle(row, speakerSubtitle(String.join(", ", kept)));
                    haChanged();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String speakerSubtitle(String summary) {
        return summary.isEmpty() ? "None: pick the speakers whose music shows on the Now Playing card" : summary;
    }

    private void haChanged() {
        HaLink.get().onSettingsChanged();
    }

    private void refreshHaStatus() {
        if (haStatusRow != null) updateSubtitle(haStatusRow, haStatusText());
    }

    private String haStatusText() {
        if (HomeKeyService.getInstance() == null) {
            return "Needs the Home key service (turn it on in Accessibility settings)";
        }
        switch (HaLink.getStatus()) {
            case CONNECTING: return "Connecting…";
            case CONNECTED: return "Connected";
            case AUTH_FAILED: return "Home Assistant rejected the access token";
            case NETWORK_UNREACHABLE: return "No network";
            default: return "Off, or address and token not set";
        }
    }

    /**
     * A row that opens a text-entry dialog. The subtitle shows the value, or the hint when empty; a masked
     * row (a secret) is never prefilled and shows only "Set". {@code onSave} returns false to refuse the value.
     */
    private LinearLayout addTextSetting(LinearLayout parent, String title, String hint, String current,
                                        boolean masked, java.util.function.Predicate<String> onSave) {
        LinearLayout row = makeRow(parent, title, textSubtitle(hint, current, masked));
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            EditText et = new EditText(this);
            et.setHint(hint);
            et.setTextColor(0xFFEEEEF5);
            et.setHintTextColor(0xFF808090);
            et.setSingleLine(true);
            et.setPadding(48, 24, 48, 24);
            if (masked) {
                et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            } else {
                et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                et.setText(row.getTag() instanceof String ? (String) row.getTag() : current);
            }
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(et)
                    .setPositiveButton("Save", (d, w) -> {
                        String value = et.getText().toString().trim();
                        if (masked && value.isEmpty()) return;   // blank keeps the saved secret
                        if (!onSave.test(value)) return;
                        row.setTag(value);
                        updateSubtitle(row, textSubtitle(hint, value, masked));
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        return row;
    }

    private static String textSubtitle(String hint, String value, boolean masked) {
        if (value == null || value.isEmpty()) return hint;
        return masked ? "Set" : value;
    }

    // ── Location setting ───────────────────────────────────────────────────

    private void addLocationSetting(LinearLayout parent) {
        String name = LocationSettings.getName(this);
        String mode = !LocationSettings.isCustom(this) ? "Default"
                : LocationSettings.isManual(this) ? "Manual" : "Auto-detected";
        LinearLayout row = makeRow(parent, "Weather & Prayer Location", name + "  •  " + mode);
        row.setOnClickListener(v -> showLocationMenu(row));
    }

    private void showLocationMenu(LinearLayout row) {
        new AlertDialog.Builder(this)
                .setTitle("Location")
                .setItems(new String[]{"Search city", "Use device location", "Reset to default (" + LocationSettings.DEFAULT_NAME + ")"}, (d, which) -> {
                    switch (which) {
                        case 0: showCitySearchDialog(row); break;
                        case 1: detectDeviceLocation(row); break;
                        case 2: resetToDefault(row); break;
                    }
                })
                .show();
    }

    private void showCitySearchDialog(LinearLayout row) {
        EditText et = new EditText(this);
        et.setHint("City name, e.g. Kuala Lumpur");
        et.setTextColor(0xFFEEEEF5);
        et.setHintTextColor(0xFF808090);
        et.setSingleLine(true);
        et.setPadding(48, 24, 48, 24);
        new AlertDialog.Builder(this)
                .setTitle("Search City")
                .setView(et)
                .setPositiveButton("Search", (d, w) -> {
                    String q = et.getText().toString().trim();
                    if (!q.isEmpty()) searchCityAndPick(q, row);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private void searchCityAndPick(String query, LinearLayout row) {
        ProgressDialog progress = new ProgressDialog(this);
        progress.setMessage("Searching…");
        progress.setCancelable(false);
        progress.show();
        LocationSettings.search(query, results -> {
            progress.dismiss();
            if (results.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle("No results")
                        .setMessage("No cities found for \"" + query + "\".")
                        .setPositiveButton("OK", null).show();
                return;
            }
            String[] names = new String[results.size()];
            for (int i = 0; i < results.size(); i++) names[i] = results.get(i).toString();
            new AlertDialog.Builder(this)
                    .setTitle("Select City")
                    .setItems(names, (d, which) -> {
                        LocationSettings.Result r = results.get(which);
                        LocationSettings.save(this, r, true);
                        updateSubtitle(row, r.name + "  •  Manual");
                    })
                    .show();
        });
    }

    @SuppressWarnings("deprecation")
    private void detectDeviceLocation(LinearLayout row) {
        ProgressDialog progress = new ProgressDialog(this);
        progress.setMessage("Detecting location…");
        progress.setCancelable(false);
        progress.show();
        LocationSettings.detectAuto(this, result -> {
            progress.dismiss();
            if (result == null) {
                new AlertDialog.Builder(this)
                        .setTitle("Location unavailable")
                        .setMessage("Could not get device location. Try searching for a city instead.")
                        .setPositiveButton("OK", null).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Use this location?")
                    .setMessage(result.toString())
                    .setPositiveButton("Yes", (d, w) -> {
                        LocationSettings.save(this, result, false);
                        updateSubtitle(row, result.name + "  •  Auto-detected");
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void resetToDefault(LinearLayout row) {
        LocationSettings.reset(this);
        updateSubtitle(row, LocationSettings.DEFAULT_NAME + "  •  Default");
    }

    // ── Wallpaper rotation frequency picker ───────────────────────────────

    private static final String[] ROTATION_LABELS = {
            "Never (only on launch)",
            "30 seconds",
            "1 minute",
            "5 minutes",
            "15 minutes",
            "30 minutes",
            "1 hour",
            "2 hours"
    };
    // Stored in seconds; 0 = never
    private static final int[] ROTATION_SECONDS = {0, 30, 60, 300, 900, 1800, 3600, 7200};

    private void addWallpaperRotationPicker(LinearLayout parent, long currentIntervalMs) {
        // Find the closest matching label for the current setting
        int bestIdx = 5; // default: 30 minutes
        long bestDiff = Long.MAX_VALUE;
        for (int i = 0; i < ROTATION_SECONDS.length; i++) {
            long diff = Math.abs(currentIntervalMs - (long) ROTATION_SECONDS[i] * 1000L);
            if (diff < bestDiff) { bestDiff = diff; bestIdx = i; }
        }
        if (currentIntervalMs <= 0) bestIdx = 0;

        final int[] sel = {bestIdx};
        LinearLayout row = makeRow(parent, "Wallpaper Change Frequency", ROTATION_LABELS[bestIdx]);
        row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Change Wallpaper Every")
                .setSingleChoiceItems(ROTATION_LABELS, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton("OK", (d, w) -> {
                    int seconds = ROTATION_SECONDS[sel[0]];
                    // Save seconds; clear minutes so seconds takes precedence
                    Config.save(cfgDir, "wallpaper_seconds", seconds);
                    Config.save(cfgDir, "wallpaper_minutes", 0);
                    updateSubtitle(row, ROTATION_LABELS[sel[0]]);
                })
                .setNegativeButton("Cancel", null)
                .show());
    }

    // ── Online wallpaper collection picker ────────────────────────────────

    private static final String[] COLLECTION_LABELS = {
            "All Collections",
            "Malaysia",
            "Space & Cosmos",
            "Nature & Forests",
            "City & Architecture",
            "Atmospheric"
    };
    private static final String[] COLLECTION_KEYS = {
            "All",
            "Malaysia",
            "Space",
            "Nature",
            "Cityscape",
            "Atmospheric"
    };

    private LinearLayout addWallpaperCollectionPicker(LinearLayout parent, String currentCategory) {
        int currentIdx = 0;
        for (int i = 0; i < COLLECTION_KEYS.length; i++) {
            if (COLLECTION_KEYS[i].equalsIgnoreCase(currentCategory)) { currentIdx = i; break; }
        }
        final int[] sel = {currentIdx};
        LinearLayout row = makeRow(parent, "Online Wallpaper Collection", COLLECTION_LABELS[currentIdx]);
        row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Select Collection")
                .setSingleChoiceItems(COLLECTION_LABELS, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton("OK", (d, w) -> {
                    String chosen = COLLECTION_KEYS[sel[0]];
                    if (!chosen.equalsIgnoreCase(currentCategory)) {
                        // Clear cache so fresh wallpapers for the new category are downloaded
                        new Thread(() -> OnlineWallpapers.clearCache(this), "wpclear").start();
                    }
                    Config.save(cfgDir, "wallpaper_category", chosen);
                    updateSubtitle(row, COLLECTION_LABELS[sel[0]]);
                })
                .setNegativeButton("Cancel", null)
                .show());
        return row;
    }

    // ── Aerial scene picker ────────────────────────────────────────────────

    private static final String[] SCENE_KEYS   = {"beach","city","countryside","nature","sea","space","waterfall"};
    private static final String[] SCENE_LABELS = {"Beach","City","Countryside","Nature","Sea","Space","Waterfall"};

    private LinearLayout addAerialScenePicker(LinearLayout parent, Set<String> currentScenes) {
        boolean[] checked = new boolean[SCENE_KEYS.length];
        for (int i = 0; i < SCENE_KEYS.length; i++)
            checked[i] = currentScenes.isEmpty() || currentScenes.contains(SCENE_KEYS[i]);

        String subtitle = currentScenes.isEmpty() ? "All scenes" : currentScenes.size() + " selected";
        LinearLayout row = makeRow(parent, "Aerial Scene Types", subtitle);
        row.setOnClickListener(v -> {
            boolean[] tmp = checked.clone();
            new AlertDialog.Builder(this)
                    .setTitle("Select Scene Types")
                    .setMultiChoiceItems(SCENE_LABELS, tmp, (d, which, isChecked) -> tmp[which] = isChecked)
                    .setPositiveButton("OK", (d, w) -> {
                        System.arraycopy(tmp, 0, checked, 0, checked.length);
                        Set<String> selected = new HashSet<>();
                        for (int i = 0; i < SCENE_KEYS.length; i++)
                            if (checked[i]) selected.add(SCENE_KEYS[i]);
                        // If all selected, store empty array (= all scenes = default)
                        boolean allSelected = selected.size() == SCENE_KEYS.length;
                        JSONArray arr = new JSONArray();
                        if (!allSelected) for (String s : selected) arr.put(s);
                        Config.save(cfgDir, "aerial_scenes", arr);
                        updateSubtitle(row, allSelected ? "All scenes" : selected.size() + " selected");
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        return row;
    }

    // ── Hidden apps manager ────────────────────────────────────────────────

    private void addHiddenAppsManager(LinearLayout parent, List<String> hiddenPkgs) {
        PackageManager pm = getPackageManager();
        // Only show apps that are actually installed on this device
        hiddenPkgs.removeIf(pkg -> {
            try { pm.getApplicationInfo(pkg, 0); return false; }
            catch (PackageManager.NameNotFoundException e) { return true; }
        });
        if (hiddenPkgs.isEmpty()) {
            LinearLayout row = makeRow(parent, "No hidden apps", "");
            row.setFocusable(false);
            row.setClickable(false);
            return;
        }
        for (String pkg : hiddenPkgs) {
            String label = pkg;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                label = pm.getApplicationLabel(ai).toString();
            } catch (PackageManager.NameNotFoundException ignored) {}
            final String pkgFinal = pkg;
            final String labelFinal = label;
            LinearLayout row = makeRow(parent, labelFinal, pkg);
            TextView unhideBtn = new TextView(this);
            unhideBtn.setText("Unhide");
            unhideBtn.setTextColor(0xFF6E6EBF);
            unhideBtn.setTextSize(14f);
            unhideBtn.setPadding(24, 0, 0, 0);
            row.addView(unhideBtn);
            row.setOnClickListener(v -> {
                hiddenPkgs.remove(pkgFinal);
                JSONArray arr = new JSONArray();
                for (String p : hiddenPkgs) arr.put(p);
                Config.save(cfgDir, "hidden_apps", arr);
                parent.removeView(row);
                if (hiddenPkgs.isEmpty()) {
                    LinearLayout empty = makeRow(parent, "No hidden apps", "");
                    empty.setFocusable(false);
                    empty.setClickable(false);
                }
            });
        }
    }

    // ── Section header ─────────────────────────────────────────────────────

    private void addSection(LinearLayout parent, String title) {
        TextView tv = new TextView(this);
        tv.setText(title.toUpperCase());
        tv.setTextColor(0xFF6E6EBF);
        tv.setTextSize(12f);
        tv.setLetterSpacing(0.12f);
        tv.setPadding(0, 40, 0, 12);
        parent.addView(tv);

        View divider = new View(this);
        divider.setBackgroundColor(0x33FFFFFF);
        parent.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
    }

    // ── Toggle row ─────────────────────────────────────────────────────────

    private LinearLayout addToggle(LinearLayout parent, String title, String subtitle,
                                   boolean initial, Callback<Boolean> onChange) {
        LinearLayout row = makeRow(parent, title, subtitle);
        Switch sw = new Switch(this);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, checked) -> onChange.accept(checked));
        row.addView(sw);
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        return row;
    }

    private void setRowEnabled(LinearLayout row, boolean enabled) {
        if (row == null) return;
        row.setAlpha(enabled ? 1f : 0.35f);
        row.setClickable(enabled);
        row.setFocusable(enabled);
    }

    // ── Icon pack picker ───────────────────────────────────────────────────

    private void addIconPackPicker(LinearLayout parent, String currentPack) {
        List<ResolveInfo> resolved = getPackageManager()
                .queryIntentActivities(new Intent("org.adw.launcher.THEMES"), 0);

        List<String> names = new ArrayList<>();
        List<String> packages = new ArrayList<>();
        names.add("None (system icons)");
        packages.add("");
        for (ResolveInfo ri : resolved) {
            names.add(ri.loadLabel(getPackageManager()).toString());
            packages.add(ri.activityInfo.packageName);
        }

        int currentIdx = packages.indexOf(currentPack);
        if (currentIdx < 0) currentIdx = 0;
        final int[] sel = {currentIdx};
        String subtitle = names.get(currentIdx);
        LinearLayout row = makeRow(parent, "Icon Pack", subtitle);

        final String[] namesArr = names.toArray(new String[0]);
        row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Select Icon Pack")
                .setSingleChoiceItems(namesArr, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton("OK", (d, w) -> {
                    String pkg = packages.get(sel[0]);
                    Config.save(cfgDir, "icon_pack", pkg);
                    updateSubtitle(row, namesArr[sel[0]]);
                })
                .setNegativeButton("Cancel", null)
                .show());
    }

    // ── List-choice setting ────────────────────────────────────────────────

    private void addListSetting(LinearLayout parent, String title,
                                String[] labels, int[] values, int currentValue,
                                Callback<Integer> onChange) {
        int idx = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == currentValue) { idx = i; break; }
        final int[] sel = {idx};
        LinearLayout row = makeRow(parent, title, labels[idx]);
        row.setFocusable(true);
        row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton("OK", (d, w) -> {
                    onChange.accept(values[sel[0]]);
                    updateSubtitle(row, labels[sel[0]]);
                })
                .setNegativeButton("Cancel", null)
                .show());
    }

    // ── Seek-bar setting ───────────────────────────────────────────────────

    private void addSeekBar(LinearLayout parent, String title,
                            int initial, int min, int max, Callback<Integer> onChange) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 20, 0, 20);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView lbl = makeLabel(title);
        TextView val = new TextView(this);
        val.setText(String.valueOf(initial));
        val.setTextColor(0xFFB0B0C8);
        val.setTextSize(14f);
        titleRow.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(val);
        col.addView(titleRow);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(initial - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                int v = p + min;
                val.setText(String.valueOf(v));
                if (user) onChange.accept(v);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(sb);
        parent.addView(col);
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    private LinearLayout makeRow(LinearLayout parent, String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, 20, 0, 20);
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(getFocusableBackground());

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = makeLabel(title);
        col.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(this);
            subTv.setText(subtitle);
            subTv.setTextColor(0xFF808090);
            subTv.setTextSize(13f);
            subTv.setTag("subtitle");
            col.addView(subTv);
        }

        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
        return row;
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xFFEEEEF5);
        tv.setTextSize(16f);
        return tv;
    }

    private void updateSubtitle(LinearLayout row, String text) {
        ViewGroup col = (ViewGroup) row.getChildAt(0);
        if (col == null) return;
        for (int i = 0; i < col.getChildCount(); i++) {
            View v = col.getChildAt(i);
            if ("subtitle".equals(v.getTag())) {
                ((TextView) v).setText(text);
                return;
            }
        }
    }

    private android.graphics.drawable.StateListDrawable getFocusableBackground() {
        android.graphics.drawable.StateListDrawable sld = new android.graphics.drawable.StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused},
                new android.graphics.drawable.ColorDrawable(0x33FFFFFF));
        sld.addState(new int[]{},
                new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        return sld;
    }

    interface Callback<T> {
        void accept(T value);
    }
}
