package ua.bloodlegion.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.WindowManager;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.*;

public final class MainActivity extends Activity {
    private static final String COLAB =
        "https://colab.research.google.com/github/ivan939-blip/BLOOD-LEGION-AI/blob/main/BLOOD-LEGION-480p-Colab.ipynb";
    private static final String MAGIC_WEB = "https://magichour.ai/products/text-to-video";
    private static final int WAN = 0, MAGIC = 1, COLAB_MODE = 2, AGNES = 3, AUTO = 4;
    private int provider;
    private String gateway = "";
    private String gatewayToken = "";
    private static final String SPACE_HOST = "ivan939-blip-blood-legion-ai.hf.space";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private PosterHome home;
    private ScrollView studio;
    private TextView studioTitle;
    private TextView status;
    private EditText prompt;
    private Spinner aspect;
    private Spinner duration;
    private Button generate;
    private Button download;
    private VideoView player;
    private Uri video;
    private boolean direct;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        direct = preferences.getBoolean("direct", false);
        provider = preferences.getInt("provider", AUTO);
        gateway = preferences.getString("gateway", "");
        gatewayToken = preferences.getString("gatewayToken", "");
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        panel.setPadding(padding, padding, padding, padding);
        panel.setBackgroundColor(0xff15090f);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xff080407);
        studio = new ScrollView(this);
        studio.setFillViewport(true);
        studio.addView(panel);
        root.addView(studio, new FrameLayout.LayoutParams(-1, -1));
        home = new PosterHome();
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        getWindow().setStatusBarColor(0xff080407);
        getWindow().setNavigationBarColor(0xff080407);
        showHome();

        button(panel, "‹ Головна", this::showHome);
        studioTitle = new TextView(this);
        studioTitle.setTextSize(26);
        studioTitle.setTextColor(0xffffa3ad);
        studioTitle.setPadding(0, dp(12), 0, dp(8));
        panel.addView(studioTitle);
        status = new TextView(this);
        status.setTextColor(0xfff3dce3);
        panel.addView(status);
        prompt = new EditText(this);
        prompt.setHint("Опиши сцену для відео");
        prompt.setMinLines(3);
        prompt.setTextColor(0xffffe5eb);
        prompt.setHintTextColor(0xffcc9ea7);
        panel.addView(prompt);
        aspect = select(panel, "Формат кадру", "9:16", "16:9");
        duration = select(panel, "Тривалість", "2 с", "4 с");
        generate = button(panel, "Створити відео", this::startGeneration);
        button(panel, "Вибрати генератор", this::chooseProvider);
        button(panel, "Перевірити ліміти", this::checkLimits);
        button(panel, "Відкрити Colab", () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(COLAB))));
        button(panel, "Налаштування", this::settings);
        player = new VideoView(this);
        player.setVisibility(View.GONE);
        panel.addView(player, new LinearLayout.LayoutParams(-1, (int) (240 * getResources().getDisplayMetrics().density)));
        MediaController controls = new MediaController(this);
        player.setMediaController(controls);
        player.setOnErrorListener((mp, what, extra) -> {
            status.setText("Попередній перегляд не відкрився. Спробуй завантажити MP4.");
            return true;
        });
        download = button(panel, "Завантажити MP4", this::saveVideo);
        download.setVisibility(View.GONE);
        refresh();
    }

    private Spinner select(LinearLayout panel, String name, String... values) {
        TextView label = new TextView(this);
        label.setText(name);
        panel.addView(label);
        Spinner spinner = new Spinner(this);
        spinner.setContentDescription(name);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        panel.addView(spinner);
        return spinner;
    }

    private Button button(LinearLayout panel, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        button.setAllCaps(false);
        int[][] states = {{-android.R.attr.state_enabled}, {}};
        button.setTextColor(new ColorStateList(states, new int[]{0xffaa7b85, 0xffffe7ea}));
        GradientDrawable surface = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xff541722, 0xff210b13});
        surface.setCornerRadius(dp(10));
        surface.setStroke(dp(1), 0xffad4455);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55ff7288), surface, null));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48));
        params.topMargin = dp(8);
        panel.addView(button, params);
        return button;
    }

    private int dp(int amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }

    private void showHome() {
        if (player != null && player.isPlaying()) player.pause();
        View focused = getCurrentFocus();
        if (focused != null) {
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
        studio.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
        fullscreen(true);
    }

    private void showStudio(boolean music) {
        studioTitle.setText(music ? "AI MUSIC VIDEO" : "AI SERIES");
        prompt.setHint(music ? "Опиши візуальну сцену для кліпу" : "Опиши сцену для відео");
        home.setVisibility(View.GONE);
        studio.setVisibility(View.VISIBLE);
        fullscreen(false);
    }

    private void fullscreen(boolean enabled) {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode = enabled
            ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
        getWindow().setAttributes(attributes);
        View decor = getWindow().getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller == null) return;
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (enabled) controller.hide(WindowInsets.Type.systemBars());
            else controller.show(WindowInsets.Type.systemBars());
        } else {
            decor.setSystemUiVisibility(enabled ? View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
        }
    }

    private void showProjects() {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Проєкти")
            .setMessage(video == null ? "У цьому сеансі ще немає відео." : "Останнє відео готове до перегляду.")
            .setPositiveButton("Завантаження", (window, which) ->
                startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)))
            .setNegativeButton("Закрити", null);
        if (video != null) dialog.setNeutralButton("Переглянути", (window, which) -> {
            showStudio(false);
            player.start();
        });
        dialog.show();
    }

    @Override public void onBackPressed() {
        if (studio.getVisibility() == View.VISIBLE) showHome();
        else super.onBackPressed();
    }

    private final class PosterHome extends FrameLayout {
        private final float[][] areas = {
            {.23f, .53f, .85f, .65f},
            {.23f, .66f, .85f, .79f},
            {.06f, .84f, .38f, .99f},
            {.38f, .84f, .64f, .99f},
            {.64f, .84f, .96f, .99f}
        };

        PosterHome() {
            super(MainActivity.this);
            setBackgroundColor(Color.BLACK);
            View artwork = new PosterArtwork();
            artwork.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(artwork, new FrameLayout.LayoutParams(-1, -1));
            target("AI SERIES", () -> showStudio(false));
            target("AI MUSIC VIDEO", () -> showStudio(true));
            target("Головна", MainActivity.this::showHome);
            target("Проєкти", MainActivity.this::showProjects);
            target("Налаштування", MainActivity.this::settings);
        }

        private void target(String label, Runnable action) {
            Button area = new Button(MainActivity.this);
            area.setContentDescription(label);
            area.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66ff596b), null,
                new android.graphics.drawable.ColorDrawable(Color.WHITE)));
            area.setOnClickListener(view -> action.run());
            addView(area, new FrameLayout.LayoutParams(-1, -1));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int height = b - t;
            PosterLayout layout = new PosterLayout(width, height);
            place(getChildAt(0), 0, 0, width, height);
            for (int index = 0; index < areas.length; index++) {
                float[] area = areas[index];
                place(getChildAt(index + 1), layout.x(area[0]), layout.y(area[1]),
                    layout.x(area[2]), layout.y(area[3]));
            }
        }

        private void place(View child, int l, int t, int r, int b) {
            child.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
            child.layout(l, t, r, b);
        }
    }

    private static final class PosterLayout {
        private static final float OVERLAY_START = .34f;
        final int width;
        final int height;
        final float left;
        final float artworkWidth;
        final float artworkHeight;
        final float top;
        final boolean layered;

        PosterLayout(int width, int height) {
            this.width = width;
            this.height = height;
            artworkWidth = Math.min(width, height * 1199f / 1312f);
            artworkHeight = artworkWidth * 1312f / 1199f;
            left = (width - artworkWidth) / 2;
            top = Math.max(0, height - artworkHeight);
            layered = artworkWidth > 0 && top > artworkHeight * .22f;
        }

        int x(float fraction) {
            return Math.round(left + fraction * artworkWidth);
        }

        int y(float fraction) {
            return Math.round(top + fraction * artworkHeight);
        }
    }

    private final class PosterArtwork extends View {
        private final Bitmap poster = BitmapFactory.decodeResource(getResources(), R.drawable.blood_home);
        private final Bitmap characters = BitmapFactory.decodeResource(getResources(), R.drawable.blood_hero);
        private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PosterArtwork() {
            super(MainActivity.this);
            fadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            PosterLayout layout = new PosterLayout(getWidth(), getHeight());
            if (layout.width == 0 || layout.height == 0) return;
            if (!layout.layered) {
                canvas.drawBitmap(poster, null, new RectF(layout.left, layout.top,
                    layout.left + layout.artworkWidth, layout.height), imagePaint);
                return;
            }

            float overlayTop = layout.top + PosterLayout.OVERLAY_START * layout.artworkHeight;
            float blendHeight = layout.artworkHeight * .09f;
            float heroHeight = Math.min(layout.height, overlayTop + 2 * blendHeight);
            drawCharacters(canvas, heroHeight, layout.width);

            int band = canvas.saveLayer(layout.left, overlayTop,
                layout.left + layout.artworkWidth, layout.height, null);
            int sourceTop = Math.round(poster.getHeight() * PosterLayout.OVERLAY_START);
            canvas.drawBitmap(poster, new Rect(0, sourceTop, poster.getWidth(), poster.getHeight()),
                new RectF(layout.left, overlayTop, layout.left + layout.artworkWidth, layout.height), imagePaint);
            fadePaint.setShader(new LinearGradient(0, overlayTop, 0, overlayTop + blendHeight,
                Color.TRANSPARENT, Color.WHITE, Shader.TileMode.CLAMP));
            canvas.drawRect(layout.left, overlayTop, layout.left + layout.artworkWidth, layout.height, fadePaint);
            canvas.restoreToCount(band);
        }

        private void drawCharacters(Canvas canvas, float height, int width) {
            float scale = Math.max(width / (float) characters.getWidth(), height / characters.getHeight());
            float artWidth = characters.getWidth() * scale;
            float left = (width - artWidth) / 2;
            int clip = canvas.save();
            canvas.clipRect(0, 0, width, height);
            canvas.drawBitmap(characters, null,
                new RectF(left, 0, left + artWidth, characters.getHeight() * scale), imagePaint);
            canvas.restoreToCount(clip);
        }
    }

    private void settings() {
        new AlertDialog.Builder(this).setTitle("Налаштування")
            .setMultiChoiceItems(new String[]{"Дозволити прямий запуск через Hugging Face"},
                new boolean[]{direct}, (dialog, position, enabled) -> {
                    direct = enabled;
                    getPreferences(MODE_PRIVATE).edit().putBoolean("direct", enabled).apply();
                    refresh();
                })
            .setNeutralButton("Сервер генерації", (dialog, which) -> configureGateway())
            .setPositiveButton("Готово", null).show();
    }

    private boolean busy;

    private void chooseProvider() {
        String[] names = {"Wan 2.1 · Hugging Face", "Magic Hour · LTX-2.5", "Wan 2.1 · Colab",
            "Agnes · Video 2.5 Flash", "Авто · Magic Hour → Agnes → Wan"};
        new AlertDialog.Builder(this).setTitle("Вибрати генератор")
            .setSingleChoiceItems(names, provider, (dialog, selection) -> {
                provider = selection;
                getPreferences(MODE_PRIVATE).edit().putInt("provider", selection).apply();
                refresh();
                dialog.dismiss();
            }).setNegativeButton("Закрити", null).show();
    }

    private void configureGateway() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), 0, dp(20), 0);
        EditText endpoint = new EditText(this);
        endpoint.setSingleLine();
        endpoint.setHint("HTTPS-адреса сервера");
        endpoint.setText(gateway);
        fields.addView(endpoint);
        EditText token = new EditText(this);
        token.setSingleLine();
        token.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint("Код доступу до сервера");
        token.setText(gatewayToken);
        fields.addView(token);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Сервер генерації")
            .setView(fields).setPositiveButton("Зберегти", null).setNegativeButton("Скасувати", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String address = endpoint.getText().toString().trim().replaceAll("/+$", "");
            String access = token.getText().toString().trim();
            if (!address.isEmpty()) {
                Uri uri = Uri.parse(address);
                if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null) {
                    endpoint.setError("Введи HTTPS-адресу сервера без параметрів.");
                    return;
                }
                if (!access.matches("[A-Za-z0-9._~-]{32,256}")) {
                    token.setError("Перевір код доступу до сервера.");
                    return;
                }
            }
            gateway = address;
            gatewayToken = address.isEmpty() ? "" : access;
            getPreferences(MODE_PRIVATE).edit().putString("gateway", gateway)
                .putString("gatewayToken", gatewayToken).apply();
            refresh();
            dialog.dismiss();
        }));
        dialog.show();
    }

    private void refresh() {
        generate.setEnabled(!busy && (provider != WAN || direct) && (provider != AGNES || !gateway.isEmpty()));
        generate.setText(provider == COLAB_MODE ? "Відкрити Colab"
            : (provider == MAGIC || provider == AUTO) && gateway.isEmpty() ? "Відкрити Magic Hour" : "Створити відео");
        duration.setEnabled(provider == WAN);
        if (busy) return;
        if (provider == MAGIC) {
            status.setText(gateway.isEmpty() ? "Magic Hour · безкоштовний генератор у браузері."
                : "Magic Hour · 480p, 3 с. Перевір баланс перед запуском.");
        } else if (provider == AGNES || provider == AUTO) {
            status.setText(gateway.isEmpty() ? "Сервер автоматичної генерації ще не налаштовано."
                : provider == AGNES ? "Agnes · 720p, 4 с. Потрібен активований безкоштовний доступ."
                : "Авто · Magic Hour 480p, потім Agnes 720p або Wan при нестачі кредитів.");
        } else if (provider == COLAB_MODE) {
            status.setText("Wan 2.1 · генерація у ноутбуці Colab.");
        } else {
            status.setText(direct ? "Wan 2.1 · перед запуском застосунок перевірить API."
                : "Hugging Face очікує на GPU. Вибери інший генератор.");
        }
    }

    private void checkLimits() {
        if ((provider != MAGIC && provider != AGNES && provider != AUTO) || gateway.isEmpty()) {
            String detail = provider == MAGIC
                ? "На сторінці Magic Hour є окрема денна квота. Basic: +100 кредитів на день вручну, максимум 7 отримань."
                : "Фіксований денний ліміт для цього генератора не підтверджено. Перевір доступність GPU у сервісі.";
            new AlertDialog.Builder(this).setTitle("Ліміти генерації").setMessage(detail)
                .setPositiveButton("Готово", null).show();
            return;
        }
        String base = gateway;
        String token = gatewayToken;
        worker.execute(() -> {
            String details;
            try {
                JSONObject data = gatewayRequest(base, token, "/v1/limits", null);
                details = data.isNull("credits") ? "Magic Hour не налаштовано."
                    : "Magic Hour: " + data.getInt("credits") + " кредитів. Орієнтир за 3 с: "
                        + data.getInt("reference_cost") + ". Basic: +100 кредитів на день вручну, максимум 7 отримань."
                        + (data.optBoolean("free_mode_available") ? "" : "\nСервер не підтвердив безкоштовний режим.");
                details += data.optBoolean("agnes_available")
                    ? "\nAgnes увімкнено. Денну квоту перевіряє провайдер."
                    : "\nAgnes не увімкнено.";
            } catch (Exception error) {
                details = "Баланс недоступний. Перевір адресу сервера та код доступу.";
            }
            String message = details;
            runOnUiThread(() -> {
                if (!isDestroyed()) new AlertDialog.Builder(this).setTitle("Magic Hour")
                    .setMessage(message).setPositiveButton("Готово", null).show();
            });
        });
    }

    private void startGeneration() {
        int selected = provider;
        if (selected == COLAB_MODE || ((selected == MAGIC || selected == AUTO) && gateway.isEmpty())) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(selected == COLAB_MODE ? COLAB : MAGIC_WEB)));
            return;
        }
        String text = prompt.getText().toString().trim();
        if (text.isEmpty() || text.codePointCount(0, text.length()) > 1200) {
            prompt.setError("Введи від 1 до 1200 символів.");
            return;
        }
        String shape = aspect.getSelectedItem().toString();
        String length = duration.getSelectedItem().toString();
        String base = gateway;
        String token = gatewayToken;
        boolean wanEnabled = direct;
        busy = true;
        refresh();
        status.setText("Перевіряю сервер і запускаю генерацію…");
        worker.execute(() -> {
            try {
                URL result;
                try {
                    result = selected == WAN ? requestVideo(text, shape, length)
                        : gatewayVideo(base, token, text, shape, selected);
                } catch (SubmissionQuota quota) {
                    if (selected != AUTO) throw quota;
                    if (!wanEnabled) {
                        runOnUiThread(() -> {
                            if (isDestroyed()) return;
                            busy = false;
                            refresh();
                            status.setText("Кредити вичерпано. Відкриваю Wan 2.1 у Colab.");
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(COLAB)));
                        });
                        return;
                    }
                    runOnUiThread(() -> {
                        if (!isDestroyed()) status.setText("Кредити вичерпано. Перемикаюсь на Wan 2.1.");
                    });
                    result = requestVideo(text, shape, length);
                }
                URL output = result;
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    refresh();
                    video = Uri.parse(output.toString());
                    player.setVisibility(View.VISIBLE);
                    player.setVideoURI(video);
                    player.start();
                    download.setVisibility(View.VISIBLE);
                    status.setText("Відео готове.");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    refresh();
                    status.setText(error instanceof GatewayFailure ? error.getMessage()
                        : "Сервер не повернув відео. Перевір вибраний генератор.");
                });
            }
        });
    }

    private static class GatewayFailure extends IOException {
        GatewayFailure(String message) { super(message); }
    }

    private static final class SubmissionQuota extends GatewayFailure {
        SubmissionQuota() { super("Вибраний генератор вичерпав кредити."); }
    }

    private static JSONObject gatewayRequest(String base, String token, String path, JSONObject body)
            throws Exception {
        HttpURLConnection connection = open(base + path);
        connection.setReadTimeout(25000);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        try {
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream stream = connection.getOutputStream()) {
                    stream.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status == 402 && body != null) throw new SubmissionQuota();
            if (status == 402) throw new GatewayFailure("Провайдер повернув помилку кредитів під час перевірки завдання.");
            if (status == 429) throw new GatewayFailure("Провайдер обмежив частоту запитів. Спробуй пізніше.");
            if (status == 409) throw new GatewayFailure("Сервер не підтвердив безкоштовний режим.");
            if (status == 401) throw new GatewayFailure("Сервер відхилив код доступу.");
            if (status != 200 && status != 202) throw new IOException("Gateway status " + status);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    connection.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder result = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) result.append(line);
                return new JSONObject(result.toString());
            }
        } finally {
            connection.disconnect();
        }
    }

    private static URL gatewayVideo(String base, String token, String prompt, String aspect, int provider) throws Exception {
        String name = provider == AGNES ? "agnes" : provider == AUTO ? "auto" : "magic";
        JSONObject body = new JSONObject().put("prompt", prompt).put("aspect", aspect).put("provider", name);
        String id = gatewayRequest(base, token, "/v1/videos", body).getString("id");
        if (!id.matches("[A-Za-z0-9_-]{1,135}")) throw new IOException("Invalid video ID");
        for (int attempt = 0; attempt < 60; attempt++) {
            Thread.sleep(3000);
            JSONObject job = gatewayRequest(base, token, "/v1/videos/" + id, null);
            switch (job.getString("status")) {
                case "complete":
                    URL output = new URL(job.getString("url"));
                    if (!"https".equals(output.getProtocol()) || output.getUserInfo() != null) {
                        throw new IOException("Unexpected video URL");
                    }
                    return output;
                case "error":
                case "canceled":
                    throw new GatewayFailure("Провайдер не завершив генерацію.");
                default:
                    break;
            }
        }
        throw new GatewayFailure("Провайдер ще обробляє відео. Перевір проєкти на сайті.");
    }

    private static URL requestVideo(String prompt, String aspect, String duration) throws Exception {
        String base = "https://" + SPACE_HOST;
        JSONObject info = new JSONObject(exchange(base + "/gradio_api/info", null));
        if (!info.getJSONObject("named_endpoints").has("/generate")) {
            throw new IOException("Generation endpoint unavailable");
        }
        JSONObject request = new JSONObject().put("data", new JSONArray().put(prompt).put(aspect).put(duration));
        JSONObject queued = new JSONObject(exchange(base + "/gradio_api/call/generate", request.toString()));
        String id = queued.getString("event_id");
        if (!id.matches("[A-Za-z0-9_-]{1,128}")) throw new IOException("Invalid event ID");

        HttpURLConnection connection = open(base + "/gradio_api/call/generate/" + id);
        connection.setRequestProperty("Accept", "text/event-stream");
        try (BufferedReader reader = reader(connection)) {
            String event = "";
            StringBuilder data = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("event:")) event = line.substring(6).trim();
                else if (line.startsWith("data:")) data.append(line.substring(5).trim());
                else if (line.isEmpty()) {
                    if ("error".equals(event)) throw new IOException("Generation failed");
                    if ("complete".equals(event)) {
                        JSONObject file = new JSONArray(data.toString()).getJSONObject(0).getJSONObject("video");
                        URL output = new URL(new URL(base), file.getString("url"));
                        if (!"https".equals(output.getProtocol()) || !SPACE_HOST.equalsIgnoreCase(output.getHost())
                                || output.getUserInfo() != null || (output.getPort() != -1 && output.getPort() != 443)) {
                            throw new IOException("Unexpected video URL");
                        }
                        return output;
                    }
                    event = "";
                    data.setLength(0);
                }
            }
            throw new EOFException("No completed video");
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(180000);
        connection.setInstanceFollowRedirects(false);
        return connection;
    }

    private static BufferedReader reader(HttpURLConnection connection) throws IOException {
        if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
        return new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8));
    }

    private static String exchange(String url, String json) throws IOException {
        HttpURLConnection connection = open(url);
        try {
            if (json != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream stream = connection.getOutputStream()) {
                    stream.write(json.getBytes(StandardCharsets.UTF_8));
                }
            }
            try (BufferedReader reader = reader(connection)) {
                StringBuilder result = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) result.append(line);
                return result.toString();
            }
        } finally {
            connection.disconnect();
        }
    }

    private void saveVideo() {
        if (video == null) return;
        String name = "blood-legion-" + System.currentTimeMillis() + ".mp4";
        DownloadManager.Request request = new DownloadManager.Request(video)
            .setTitle(name)
            .setMimeType("video/mp4")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
        getSystemService(DownloadManager.class).enqueue(request);
        status.setText("MP4 додано до черги завантаження.");
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        player.stopPlayback();
        super.onDestroy();
    }
}
