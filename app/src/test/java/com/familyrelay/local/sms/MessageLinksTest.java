package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.text.Spannable;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class MessageLinksTest {
    @Test
    public void plainNumberIsCopyAction() {
        Application app = RuntimeEnvironment.getApplication();
        TextView view = new TextView(app);
        MessageLinks.apply(view, "Your code is 482915");

        List<ClickableSpan> spans = spans(view);
        assertEquals(1, spans.size());
        CharSequence text = view.getText();
        assertEquals("482915", text.subSequence(((Spannable) text).getSpanStart(spans.get(0)),
                ((Spannable) text).getSpanEnd(spans.get(0))).toString());
    }

    @Test
    public void webAndEmailUseSystemLinks() {
        Application app = RuntimeEnvironment.getApplication();
        TextView view = new TextView(app);
        MessageLinks.apply(view, "Visit https://example.com or mail hi@example.com");

        List<URLSpan> urls = urlSpans(view);
        assertTrue(urls.stream().anyMatch(s -> s.getURL().contains("https://example.com")));
        assertTrue(urls.stream().anyMatch(s -> s.getURL().startsWith("mailto:hi@example.com")));
    }

    @Test
    public void phoneNumberDoesNotGetDuplicateCopySpan() {
        Application app = RuntimeEnvironment.getApplication();
        TextView view = new TextView(app);
        MessageLinks.apply(view, "Call +919876543210");

        Spannable text = (Spannable) view.getText();
        ClickableSpan[] all = text.getSpans(0, text.length(), ClickableSpan.class);
        assertEquals(1, all.length);
        assertTrue(all[0] instanceof URLSpan);
    }

    private static List<ClickableSpan> spans(TextView view) {
        Spannable text = (Spannable) view.getText();
        ClickableSpan[] all = text.getSpans(0, text.length(), ClickableSpan.class);
        List<ClickableSpan> out = new ArrayList<>();
        for (ClickableSpan span : all) {
            out.add(span);
        }
        return out;
    }

    private static List<URLSpan> urlSpans(TextView view) {
        Spannable text = (Spannable) view.getText();
        URLSpan[] all = text.getSpans(0, text.length(), URLSpan.class);
        List<URLSpan> out = new ArrayList<>();
        for (URLSpan span : all) {
            out.add(span);
        }
        return out;
    }
}
