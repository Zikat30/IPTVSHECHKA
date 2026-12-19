package ua.iptvshechka.app;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "iptvshechka_prefs";
    private static final String KEY_URLS = "urls_pipe";
    private static final long WATCHDOG_MS = 30000L;

    private ExoPlayer player;
    private PlayerView playerView;
    private TextView statusText;
    private EditText playlistInput;
    private RecyclerView playlistRecycler;

    private final List<String> urls = new ArrayList<>();
    private PlaylistAdapter adapter;
    private int currentIndex = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable watchdogRunnable = new Runnable() {
        @Override
        public void run() {
            if (player != null && !urls.isEmpty()) {
                long pos = player.getCurrentPosition();
                if (!player.isPlaying() && player.getPlaybackState() != Player.STATE_ENDED) {
                    switchToNextUrl("Потік не грає, перемикаю...");
                } else if (pos == lastPosition && player.isPlaying()) {
                    switchToNextUrl("Потік завис, перемикаю...");
                }
                lastPosition = pos;
            }
            handler.postDelayed(this, WATCHDOG_MS);
        }
    };
    private long lastPosition = -1L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        playerView = findViewById(R.id.playerView);
        statusText = findViewById(R.id.statusText);
        playlistInput = findViewById(R.id.playlistInput);
        playlistRecycler = findViewById(R.id.playlistRecycler);
        Button addButton = findViewById(R.id.addButton);

        loadUrls();

        adapter = new PlaylistAdapter(urls, new PlaylistAdapter.Listener() {
            @Override
            public void onSelect(int position) {
                playAt(position, "Ручний вибір");
            }

            @Override
            public void onDelete(int position) {
                if (position >= 0 && position < urls.size()) {
                    urls.remove(position);
                    saveUrls();
                    adapter.notifyDataSetChanged();
                    if (urls.isEmpty()) {
                        statusText.setText("Статус: список порожній");
                        if (player != null) {
                            player.stop();
                        }
                    } else if (position == currentIndex) {
                        playAt(0, "Видалено активний URL");
                    }
                }
            }
        });

        playlistRecycler.setLayoutManager(new LinearLayoutManager(this));
        playlistRecycler.setAdapter(adapter);

        addButton.setOnClickListener(v -> {
            String url = playlistInput.getText().toString().trim();
            if (!TextUtils.isEmpty(url)) {
                urls.add(url);
                saveUrls();
                adapter.notifyDataSetChanged();
                playlistInput.setText("");
                if (urls.size() == 1) {
                    playAt(0, "Запуск першого URL");
                }
            }
        });

        initPlayer();
        if (!urls.isEmpty()) {
            playAt(0, "Автозапуск");
        }
    }

    private void initPlayer() {
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                switchToNextUrl("Помилка потоку, перемикаю...");
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    statusText.setText("Грає [" + (currentIndex + 1) + "/" + urls.size() + "]: " + urls.get(currentIndex));
                } else if (playbackState == Player.STATE_BUFFERING) {
                    statusText.setText("Буферизація [" + (currentIndex + 1) + "/" + urls.size() + "]");
                }
            }
        });
        handler.postDelayed(watchdogRunnable, WATCHDOG_MS);
    }

    private void playAt(int index, String reason) {
        if (urls.isEmpty()) return;
        currentIndex = ((index % urls.size()) + urls.size()) % urls.size();
        String url = urls.get(currentIndex);
        lastPosition = -1L;
        statusText.setText(reason + " (" + (currentIndex + 1) + "/" + urls.size() + ")");
        MediaItem item = MediaItem.fromUri(url);
        player.setMediaItem(item);
        player.prepare();
        player.play();
    }

    private void switchToNextUrl(String reason) {
        if (urls.size() <= 1) return;
        playAt(currentIndex + 1, reason);
    }

    private void loadUrls() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String raw = prefs.getString(KEY_URLS, "");
        urls.clear();
        if (!TextUtils.isEmpty(raw)) {
            for (String part : raw.split("\\|")) {
                String trimmed = part.trim();
                if (!TextUtils.isEmpty(trimmed)) {
                    urls.add(trimmed);
                }
            }
        }
    }

    private void saveUrls() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putString(KEY_URLS, TextUtils.join("|", urls)).apply();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(watchdogRunnable);
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    private static class PlaylistAdapter extends RecyclerView.Adapter<PlaylistAdapter.Holder> {
        interface Listener {
            void onSelect(int position);
            void onDelete(int position);
        }

        private final List<String> items;
        private final Listener listener;

        PlaylistAdapter(List<String> items, Listener listener) {
            this.items = items;
            this.listener = listener;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(android.R.layout.simple_list_item_2, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            String url = items.get(position);
            holder.title.setText("Посилання #" + (position + 1));
            holder.subtitle.setText(url + "  [утримуй щоб видалити]");
            holder.itemView.setOnClickListener(v -> listener.onSelect(holder.getBindingAdapterPosition()));
            holder.itemView.setOnLongClickListener(v -> {
                listener.onDelete(holder.getBindingAdapterPosition());
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            TextView title;
            TextView subtitle;
            Holder(View itemView) {
                super(itemView);
                title = itemView.findViewById(android.R.id.text1);
                subtitle = itemView.findViewById(android.R.id.text2);
            }
        }
    }
}
