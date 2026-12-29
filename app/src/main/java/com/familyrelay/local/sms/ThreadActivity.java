package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.familyrelay.local.OtpDetector;
import com.familyrelay.local.R;

import java.util.ArrayList;
import java.util.List;

/** Conversation view: SMS and picture messages in one timeline. */
public final class ThreadActivity extends Activity {
    private static final String EXTRA_THREAD = "thread_id";
    private static final String EXTRA_ADDRESS = "address";

    private final Handler main = new Handler(Looper.getMainLooper());
    private String address;
    private String replyAddress;
    private List<String> people = new ArrayList<>();
    private long threadId = -1L;
    private final Runnable refresh = () -> load(threadId);
    private final ContentObserver observer = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            main.removeCallbacks(refresh);
            main.postDelayed(refresh, 250L);
        }
    };
    private MessageAdapter adapter;
    private RecyclerView list;
    private TextView status;
    private TextView name;
    private TextView subtitle;
    private TextView mute;
    private LinearLayout replyBar;
    private EditText reply;
    private TextView sendReply;

    public static Intent intent(Context context, long threadId, String address) {
        return new Intent(context, ThreadActivity.class)
                .putExtra(EXTRA_THREAD, threadId)
                .putExtra(EXTRA_ADDRESS, address);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        long started = android.os.SystemClock.uptimeMillis();
        Diagnostics.markProcessStart();
        threadId = getIntent().getLongExtra(EXTRA_THREAD, -1L);
        address = getIntent().getStringExtra(EXTRA_ADDRESS);
        if (address == null && state != null) {
            address = state.getString(EXTRA_ADDRESS);
        }
        setContentView(build(threadId));
        Diagnostics.record("thread ready in "
                + (android.os.SystemClock.uptimeMillis() - started) + "ms");
    }

    @Override
    protected void onStart() {
        super.onStart();
        ContentResolver resolver = getContentResolver();
        resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer);
        resolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer);
    }

    @Override
    protected void onStop() {
        ContentResolver resolver = getContentResolver();
        resolver.unregisterContentObserver(observer);
        main.removeCallbacks(refresh);
        super.onStop();
    }

    private View build(long threadId) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Tokens.BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Tokens.applyInsets(view, insets);
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Tokens.dp(this, 4), 0, Tokens.dp(this, 8), 0);
        bar.setBackgroundColor(Tokens.BACKGROUND);
        bar.setMinimumHeight(Tokens.dp(this, 56));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(Tokens.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(getString(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        name = new TextView(this);
        name.setText(SmsRepository.title(this, address));
        name.setTextSize(16);
        name.setTextColor(Tokens.TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", 0));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(name);
        TextView subtitle = new TextView(this);
        subtitle.setText(R.string.messages_on_device);
        subtitle.setTextSize(12);
        subtitle.setTextColor(Tokens.TEXT_SECONDARY);
        titles.addView(subtitle);
        this.subtitle = subtitle;
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mute = new TextView(this);
        mute.setTextSize(14);
        mute.setGravity(Gravity.CENTER);
        mute.setPadding(Tokens.dp(this, 10), Tokens.dp(this, 12),
                Tokens.dp(this, 10), Tokens.dp(this, 12));
        mute.setMinimumHeight(Tokens.dp(this, 48));
        mute.setOnClickListener(v -> toggleMute());
        bar.addView(mute, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        renderMute(ThreadPrefs.isMuted(this, threadId));
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        adapter = new MessageAdapter(new ArrayList<>());
        list = new RecyclerView(this);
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
        status.setText(R.string.loading_messages);
        root.addView(status);

        replyBar = replyBar();
        root.addView(replyBar);

        load(threadId);
        return root;
    }

    private LinearLayout replyBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Tokens.dp(this, 12), Tokens.dp(this, 8),
                Tokens.dp(this, 12), Tokens.dp(this, 8));
        row.setBackgroundColor(Tokens.SURFACE);

        reply = new EditText(this);
        reply.setHint(R.string.message);
        reply.setTextSize(15);
        reply.setHintTextColor(Tokens.TEXT_SECONDARY);
        reply.setTextColor(Tokens.TEXT);
        reply.setSingleLine(true);
        reply.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        reply.setBackground(Tokens.rounded(this, Tokens.SURFACE_VARIANT, 20));
        reply.setPadding(Tokens.dp(this, 14), Tokens.dp(this, 10),
                Tokens.dp(this, 14), Tokens.dp(this, 10));
        reply.setMinHeight(Tokens.dp(this, 48));
        reply.setContentDescription(getString(R.string.message_text));
        row.addView(reply, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sendReply = new TextView(this);
        sendReply.setText(R.string.send);
        sendReply.setTextSize(14);
        sendReply.setTextColor(Tokens.ON_PRIMARY);
        sendReply.setTypeface(Typeface.create("sans-serif-medium", 0));
        sendReply.setGravity(Gravity.CENTER);
        sendReply.setBackground(Tokens.rounded(this, Tokens.PRIMARY, 20));
        sendReply.setContentDescription(getString(R.string.send_message));
        sendReply.setOnClickListener(v -> submitReply());
        sendReply.setMinimumHeight(Tokens.dp(this, 48));
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(
                Tokens.dp(this, 64), ViewGroup.LayoutParams.WRAP_CONTENT);
        sendParams.leftMargin = Tokens.dp(this, 8);
        row.addView(sendReply, sendParams);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        wrap.addView(row);
        return wrap;
    }

    private void toggleMute() {
        boolean muted = !ThreadPrefs.isMuted(this, threadId);
        ThreadPrefs.setMuted(this, threadId, muted);
        if (muted) {
            MessageNotifications.clearThread(this, threadId);
        }
        renderMute(muted);
        Toast.makeText(this, muted
                ? R.string.conversation_muted : R.string.conversation_unmuted,
                Toast.LENGTH_SHORT).show();
    }

    private void renderMute(boolean muted) {
        mute.setText(muted ? R.string.unmute : R.string.mute);
        mute.setTextColor(muted ? Tokens.PRIMARY : Tokens.TEXT_SECONDARY);
        mute.setContentDescription(getString(muted
                ? R.string.unmute_conversation : R.string.mute_conversation));
        subtitle.setText(muted ? R.string.muted_no_alerts : R.string.messages_on_device);
    }

    private void submitReply() {
        String text = reply.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        String target = replyAddress;
        boolean group = target == null && people.size() > 1;
        if (target == null && !group) {
            return;
        }
        reply.setEnabled(false);
        sendReply.setAlpha(0.6f);
        List<String> recipients = new ArrayList<>(people);
        new Thread(() -> {
            try {
                int failed = target != null
                        ? 0 : SmsSender.sendGroup(this, threadId, recipients, text);
                if (target != null) {
                    SmsSender.send(this, target, text);
                }
                main.post(() -> {
                    reply.setText("");
                    reply.setEnabled(true);
                    sendReply.setAlpha(1f);
                    if (failed > 0) {
                        Toast.makeText(this, getString(R.string.sent_to_recipients,
                                recipients.size() - failed, recipients.size()),
                                Toast.LENGTH_LONG).show();
                    }
                    load(threadId);
                });
            } catch (RuntimeException e) {
                main.post(() -> {
                    reply.setEnabled(true);
                    sendReply.setAlpha(1f);
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "thread-send").start();
    }

    private void load(long threadId) {
        new Thread(() -> {
            try {
                SmsRepository.markRead(this, threadId);
                List<String> roster = SmsRepository.participants(this, threadId);
                List<SmsRepository.Message> messages =
                        SmsRepository.thread(this, threadId, 400);
                MessageNotifications.clearThread(this, threadId);
                main.post(() -> {
                    people = roster;
                    String label = SmsRepository.participantLabel(ThreadActivity.this, roster);
                    if (label != null) {
                        name.setText(label);
                    }
                    boolean group = roster.size() > 1;
                    replyBar.setVisibility(View.VISIBLE);
                    replyAddress = group || roster.isEmpty()
                            ? null : roster.get(0);
                    if (!group && replyAddress == null) {
                        replyAddress = address;
                    }
                    adapter.set(messages);
                    status.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
                    status.setText(R.string.no_messages_in_conversation);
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
            if (!messages.isEmpty()) {
                list.post(() -> list.scrollToPosition(items.size() - 1));
            }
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
                picture.setContentDescription(getString(R.string.picture_message));
                picture.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                picture.setVisibility(View.GONE);
                bubble.addView(picture);
                body = new TextView(ThreadActivity.this);
                body.setTextSize(15);
                body.setTextColor(Tokens.TEXT);
                body.setLineSpacing(Tokens.dp(ThreadActivity.this, 2), 1f);
                body.setHighlightColor(Tokens.PRIMARY_CONTAINER);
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

            /** A push with no parts yet: one tappable line, no picture. */
            private void bindPending(SmsRepository.Message message, int max) {
                int margin = Tokens.dp(ThreadActivity.this, 28);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                params.leftMargin = 0;
                params.rightMargin = margin;
                bubble.setLayoutParams(params);
                picture.setImageDrawable(null);
                picture.setVisibility(View.GONE);
                body.setVisibility(View.VISIBLE);
                body.setText(message.body);
                body.setTextColor(Tokens.PRIMARY);
                body.setTypeface(Typeface.create("sans-serif-medium", 0));
                body.setMaxWidth(max);
                body.setContentDescription(getString(R.string.download_picture_message));
                body.setMovementMethod(null);
                body.setLinksClickable(false);
                body.setOnClickListener(v -> startDownload(message.id));
                copy.setVisibility(View.GONE);
                copy.setOnClickListener(null);
                String stamp = SmsRepository.fullTime(message.date)
                        + getString(R.string.not_downloaded_suffix);
                time.setText(stamp);
                time.setGravity(Gravity.START);
                bubble.setOnLongClickListener(null);
                line.setContentDescription(getString(R.string.picture_message_with_body,
                        message.body, stamp));
                Accessibility.hideChildren(line);
            }

            void bind(SmsRepository.Message message) {
                boolean outgoing = message.outgoing();
                line.setGravity(outgoing ? Gravity.END : Gravity.START);
                bubble.setBackground(Tokens.rounded(ThreadActivity.this,
                        outgoing ? Tokens.PRIMARY_CONTAINER : Tokens.SURFACE_VARIANT, 16));
                int max = (int) (getResources().getDisplayMetrics().widthPixels * 0.78f);
                if (message.pending) {
                    bindPending(message, max);
                    return;
                }
                body.setTextColor(Tokens.TEXT);
                body.setTypeface(Typeface.create("sans-serif", 0));
                body.setOnClickListener(null);
                body.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
                body.setLinksClickable(true);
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
                MessageLinks.apply(body, message.body);
                CharSequence stamp = outgoing
                        ? DeliveryTicks.stamp(ThreadActivity.this, message)
                        : SmsRepository.fullTime(message.date);
                time.setText(stamp);
                time.setGravity(outgoing ? Gravity.END : Gravity.START);
                line.setContentDescription((outgoing ? getString(R.string.sent_label)
                        : getString(R.string.received_label))
                        + (message.picture != null ? getString(R.string.picture_label) : "")
                        + message.body + ", " + stamp);
                Accessibility.hideChildren(line);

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
                    copy.setText(getString(R.string.copy_code, code));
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

    private void startDownload(long id) {
        Toast.makeText(this, R.string.downloading_picture, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                MmsDownloader.retry(this, id);
            } catch (RuntimeException e) {
                Diagnostics.record("mms retry failed: " + e.getClass().getSimpleName());
            }
            main.post(() -> load(threadId));
        }, "mms-retry").start();
    }

    private void copyCode(String code) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(ClipboardManager.class);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    getString(R.string.verification_code), code));
            Toast.makeText(this, R.string.code_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void copyText(String text) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(ClipboardManager.class);
        if (clipboard != null && text != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    getString(R.string.message), text));
            Toast.makeText(this, R.string.message_copied, Toast.LENGTH_SHORT).show();
        }
    }
}
