package ua.bloodlegion.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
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
    private static final String SPACE_HOST = "ivan939-blip-blood-legion-ai.hf.space";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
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
        direct = getPreferences(MODE_PRIVATE).getBoolean("direct", false);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        panel.setPadding(padding, padding, padding, padding);
        panel.setBackgroundColor(0xff15090f);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("BLOOD LEGION AI");
        title.setTextSize(30);
        title.setTextColor(0xffff7890);
        panel.addView(title);
        status = new TextView(this);
        status.setTextColor(0xfff3dce3);
        panel.addView(status);
        prompt = new EditText(this);
        prompt.setHint("Опиши сцену для відео");
        prompt.setMinLines(3);
        panel.addView(prompt);
        aspect = select(panel, "Формат кадру", "16:9", "9:16");
        duration = select(panel, "Тривалість", "2 с", "4 с");
        generate = button(panel, "Створити відео", this::startGeneration);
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
        panel.addView(button);
        return button;
    }

    private void settings() {
        new AlertDialog.Builder(this).setTitle("Налаштування")
            .setMultiChoiceItems(new String[]{"Дозволити прямий запуск через Hugging Face"},
                new boolean[]{direct}, (dialog, position, enabled) -> {
                    direct = enabled;
                    getPreferences(MODE_PRIVATE).edit().putBoolean("direct", enabled).apply();
                    refresh();
                })
            .setPositiveButton("Готово", null).show();
    }

    private boolean busy;

    private void refresh() {
        generate.setEnabled(direct && !busy);
        if (!busy) {
            status.setText(direct ? "Перед запуском застосунок перевірить API."
                : "Hugging Face очікує на GPU. Для генерації відкрий Colab.");
        }
    }

    private void startGeneration() {
        String text = prompt.getText().toString().trim();
        if (text.isEmpty() || text.codePointCount(0, text.length()) > 1200) {
            prompt.setError("Введи від 1 до 1200 символів.");
            return;
        }
        String shape = aspect.getSelectedItem().toString();
        String length = duration.getSelectedItem().toString();
        busy = true;
        generate.setEnabled(false);
        status.setText("Перевіряю сервер і запускаю генерацію…");
        worker.execute(() -> {
            try {
                URL result = requestVideo(text, shape, length);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    generate.setEnabled(direct);
                    video = Uri.parse(result.toString());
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
                    generate.setEnabled(direct);
                    status.setText("Сервер не повернув відео. Спробуй знову або відкрий Colab.");
                });
            }
        });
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
