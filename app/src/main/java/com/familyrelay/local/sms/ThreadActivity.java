package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.familyrelay.local.OtpDetector;

import java.util.ArrayList;
import java.util.List;

/** Read-only conversation view for M0. Sending lands in M1. */
public final class ThreadActivity extends Activity {
    private static final String EXTRA_THREAD = "thread_id";
    private static final String EXTRA_ADDRESS = "address";

    private final Handler main = new Handler(Looper.getMainLooper());
    private MessageAdapter adapter;
    private TextView status;
    private String address;

    public static Intent intent(Context context, long threadId, String address) {
        return new Intent(context, ThreadActivity.class)
                .putExtra(EXTRA_THREAD, threadId)
                .putExtra(EXTRA_ADDRESS, address);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        long started = android.os.SystemClock.uptimeMillis();
        Diagnostics.markProcessStart();
        long threadId = getIntent().getLongExtra(EXTRA_THREAD, -1L);
        address = getIntent().getStringExtra(EXTRA_ADDRESS);
        if (address == null && state != null) {
            address = state.getString(EXTRA_ADDRESS);
        }
        setContentView(build(threadId));
        Diagnostics.record("thread ready in "
                + (android.os.SystemClock.uptimeMillis() - started) + "ms");
    }

    private View build(long threadId) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Tokens.BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(),
                        insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(),
                        insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Tokens.dp(this, 4), 0, Tokens.dp(this, 8), 0);
        bar.setBackgroundColor(Tokens.BACKGROUND);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Tokens.dp(this, 56)));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(Tokens.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(SmsRepository.title(address));
        name.setTextSize(16);
        name.setTextColor(Tokens.TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", 0));
        name.setSingleLine(true);
        titles.addView(name);
        TextView subtitle = new TextView(this);
        subtitle.setText("Messages \u00b7 on device");
        subtitle.setTextSize(12);
        subtitle.setTextColor(Tokens.TEXT_SECONDARY);
        titles.addView(subtitle);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        adapter = new MessageAdapter(new ArrayList<>());
        RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        list.setPadding(0, Tokens.dp(this, 8), 0, Tokens.dp(this, 16));
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        status = new TextView(this);
        status.setTextSize(14);
        status.setTextColor(Tokens.TEXT_SECONDARY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Tokens.dp(this, 24), Tokens.dp(this, 16),
                Tokens.dp(this, 24), Tokens.dp(this, 16));
        status.setText("Loading messages\u2026");
        root.addView(status);

        load(threadId);
        return root;
    }

    private void load(long threadId) {
        new Thread(() -> {
            try {
                List<SmsRepository.Message> messages =
                        SmsRepository.thread(this, threadId, 400);
                main.post(() -> {
                    adapter.set(messages);
                    status.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
                    status.setText("No messages in this conversation yet.");
                });
            } catch (RuntimeException e) {
                main.post(() -> {
                    status.setVisibility(View.VISIBLE);
                    status.setText(e.getMessage());
                });
            }
        }, "thread-load").start();
    }

    private final class MessageAdapter extends RecyclerView.Adapter<MessageAdapter.Holder> {
        private final List<SmsRepository.Message> items;

        MessageAdapter(List<SmsRepository.Message> items) {
            this.items = items;
        }

        void set(List<SmsRepository.Message> messages) {
            items.clear();
            items.addAll(messages);
            notifyDataSetChanged();
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            LinearLayout line = new LinearLayout(ThreadActivity.this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setPadding(Tokens.dp(ThreadActivity.this, 12), Tokens.dp(ThreadActivity.this, 2),
                    Tokens.dp(ThreadActivity.this, 12), Tokens.dp(ThreadActivity.this, 2));
            return new Holder(line);
        }

        @Override
        public void onBindViewHolder(Holder holder, int position) {
            SmsRepository.Message message = items.get(position);
            holder.bind(message);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            private final LinearLayout line;
            private final LinearLayout bubble;
            private final ImageView picture;
            private final TextView body;
            private final TextView time;
            private final TextView copy;

            Holder(LinearLayout line) {
                super(line);
                this.line = line;
                bubble = new LinearLayout(ThreadActivity.this);
                bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setPadding(Tokens.dp(ThreadActivity.this, 12),
                        Tokens.dp(ThreadActivity.this, 8),
                        Tokens.dp(ThreadActivity.this, 12),
                        Tokens.dp(ThreadActivity.this, 6));
                picture = new ImageView(ThreadActivity.this);
                picture.setAdjustViewBounds(true);
                picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
                picture.setContentDescription("Picture message");
                picture.setVisibility(View.GONE);
                bubble.addView(picture);
                body = new TextView(ThreadActivity.this);
                body.setTextSize(15);
                body.setTextColor(Tokens.TEXT);
                body.setLineSpacing(Tokens.dp(ThreadActivity.this, 2), 1f);
                bubble.addView(body);
                time = new TextView(ThreadActivity.this);
                time.setTextSize(11);
                time.setTextColor(Tokens.TEXT_SECONDARY);
                time.setPadding(0, Tokens.dp(ThreadActivity.this, 3), 0, 0);
                bubble.addView(time);
                copy = new TextView(ThreadActivity.this);
                copy.setTextSize(13);
                copy.setTextColor(Tokens.PRIMARY);
                copy.setTypeface(Typeface.create("sans-serif-medium", 0));
                copy.setPadding(0, Tokens.dp(ThreadActivity.this, 4), 0,
                        Tokens.dp(ThreadActivity.this, 2));
                copy.setVisibility(View.GONE);
                bubble.addView(copy);
                line.addView(bubble);
            }

            void bind(SmsRepository.Message message) {
                boolean outgoing = message.outgoing();
                line.setGravity(outgoing ? Gravity.END : Gravity.START);
                bubble.setBackground(Tokens.rounded(ThreadActivity.this,
                        outgoing ? Tokens.PRIMARY_CONTAINER : Tokens.SURFACE_VARIANT, 16));
                int max = (int) (getResources().getDisplayMetrics().widthPixels * 0.78f);
                boolean pictureOnly = message.picture != null
                        && "Picture message".equals(message.body);
                if (message.picture != null) {
                    picture.setImageBitmap(message.picture);
                    picture.setVisibility(View.VISIBLE);
                    picture.setMaxWidth(max);
                    picture.setMaxHeight((int) (getResources().getDisplayMetrics().heightPixels
                            * 0.45f));
                } else {
                    picture.setImageDrawable(null);
                    picture.setVisibility(View.GONE);
                }
                body.setVisibility(pictureOnly ? View.GONE : View.VISIBLE);
                body.setText(message.body);
                time.setText(SmsRepository.fullTime(message.date));
                time.setGravity(outgoing ? Gravity.END : Gravity.START);
                line.setContentDescription((outgoing ? "Sent: " : "Received: ")
                        + (message.picture != null ? "picture, " : "")
                        + message.body + ", " + SmsRepository.fullTime(message.date));

                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                params.leftMargin = outgoing ? Tokens.dp(ThreadActivity.this, 28) : 0;
                params.rightMargin = outgoing ? 0 : Tokens.dp(ThreadActivity.this, 28);
                bubble.setLayoutParams(params);
                body.setMaxWidth(max);

                String code = message.body == null ? null : OtpDetector.findCode(message.body);
                if (code != null && !outgoing) {
                    copy.setVisibility(View.VISIBLE);
                    copy.setText("Copy " + code);
                    copy.setOnClickListener(v -> copyCode(code));
                } else {
                    copy.setVisibility(View.GONE);
                    copy.setOnClickListener(null);
                }
                bubble.setOnLongClickListener(v -> {
                    if (!"Picture message".equals(message.body)) {
                        copyText(message.body);
                    }
                    return true;
                });
            }
        }
    }

    private void copyCode(String code) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(ClipboardManager.class);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Code", code));
            Toast.makeText(this, "Code copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void copyText(String text) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(ClipboardManager.class);
        if (clipboard != null && text != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Message", text));
            Toast.makeText(this, "Message copied", Toast.LENGTH_SHORT).show();
        }
    }
}
