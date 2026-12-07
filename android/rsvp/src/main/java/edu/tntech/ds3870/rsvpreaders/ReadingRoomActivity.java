package edu.tntech.ds3870.rsvpreaders;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.database.SQLException;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

public final class ReadingRoomActivity extends Activity {
    static final String OUTFIT_EXTRA = "companion_outfit";
    private static final int BOOKS_PER_SHELF = 24;
    private static final String MOTION_SETTING = "room_reduced_motion";
    private static final int INK = 0xfff4e5c4;
    private static final int BORDER = 0xff91a275;
    private static final int RAISED = 0xff1f3a30;

    private List<String> books = Collections.emptyList();
    private TextView shelfPosition;
    private TextView dialogue;
    private Button previous;
    private Button next;
    private Switch reducedMotion;
    private RoomScene scene;
    private ValueAnimator movement;
    private int shelf;
    private int line;
    private String[] dialogueLines;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setTitle("Bookworm’s reading room");
        if (saved != null) {
            shelf = saved.getInt("shelf");
            line = saved.getInt("line");
        }
        Long xp = null;
        boolean bookHistoryAvailable = true;
        FinishedBooks history = new FinishedBooks(this);
        XpLedger ledger = new XpLedger(this);
        try {
            books = history.descriptions();
        } catch (SQLException error) {
            bookHistoryAvailable = false;
        } finally {
            history.close();
        }
        try {
            xp = ledger.total();
        } catch (SQLException ignored) {
            // A missing XP total does not prevent browsing the shelf.
        } finally {
            ledger.close();
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff2c5249, 0xff263e33, 0xff142b28}));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(16), dp(20), dp(20));
        scroll.addView(page);
        setContentView(scroll);

        button(page, "Back to reader", this::finish);
        text(page, "Bookworm’s reading room", 26, true).setAccessibilityHeading(true);
        if (xp != null) {
            text(page, "Level " + (1 + xp / 120) + " · " + xp + " XP", 16, false);
        } else {
            text(page, "Saved XP unavailable", 16, false);
        }
        text(page, bookHistoryAvailable
                ? (books.size() == 1 ? "1 finished book" : books.size() + " finished books")
                : "Finished book history unavailable", 18, true);

        scene = new RoomScene();
        page.addView(scene, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        shelfPosition = text(page, "", 16, false);
        shelfPosition.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (books.size() > BOOKS_PER_SHELF) {
            previous = button(page, "Previous shelf", () -> {
                shelf--;
                showShelf();
            });
            next = button(page, "Next shelf", () -> {
                shelf++;
                showShelf();
            });
        }
        showShelf();
        if (!books.isEmpty()) {
            button(page, "Browse finished titles", () -> new AlertDialog.Builder(this)
                    .setTitle("Finished books")
                    .setItems(books.toArray(new String[0]), null)
                    .setPositiveButton("Close", null)
                    .show());
        }

        text(page, "Bookworm says", 18, true).setAccessibilityHeading(true);
        dialogue = text(page, "", 17, false);
        dialogue.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        dialogueLines = new String[]{
                books.isEmpty()
                        ? "I’ve cleared a spot on the shelf for our first finished book."
                        : "Look at those spines! Each one is a story you finished.",
                xp != null && xp >= 120
                        ? "Your check-ins helped me grow. I’m ready for another story!"
                        : "Bring me your reading XP the next time you check in.",
                "A few words today still count. I’ll be here when you come back."
        };
        showDialogue();
        button(page, "Talk to Bookworm", () -> {
            line = (line + 1) % dialogueLines.length;
            showDialogue();
        });

        reducedMotion = new Switch(this);
        reducedMotion.setText("Reduce room motion");
        reducedMotion.setTextColor(INK);
        reducedMotion.setTextSize(16);
        reducedMotion.setTypeface(Typeface.MONOSPACE);
        reducedMotion.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffa4d69b));
        reducedMotion.setTrackTintList(android.content.res.ColorStateList.valueOf(BORDER));
        reducedMotion.setMinHeight(dp(48));
        reducedMotion.setChecked(getPreferences(MODE_PRIVATE).getBoolean(MOTION_SETTING, false));
        reducedMotion.setOnCheckedChangeListener((view, checked) -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean(MOTION_SETTING, checked).apply();
            updateMovement();
        });
        page.addView(reducedMotion);
    }

    private void showShelf() {
        int shelfCount = Math.max(1, (books.size() + BOOKS_PER_SHELF - 1) / BOOKS_PER_SHELF);
        shelf = Math.max(0, Math.min(shelf, shelfCount - 1));
        scene.spines = Math.min(BOOKS_PER_SHELF, books.size() - shelf * BOOKS_PER_SHELF);
        scene.invalidate();
        shelfPosition.setText(shelfCount > 1 ? "Shelf " + (shelf + 1) + " of " + shelfCount : "");
        shelfPosition.setVisibility(shelfCount > 1 ? View.VISIBLE : View.GONE);
        if (previous != null) previous.setEnabled(shelf > 0);
        if (next != null) next.setEnabled(shelf + 1 < shelfCount);
    }

    private void showDialogue() {
        dialogue.setText(dialogueLines[line]);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("shelf", shelf);
        out.putInt("line", line);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        updateMovement();
    }

    @Override protected void onPause() {
        stopMovement();
        super.onPause();
    }

    private void updateMovement() {
        stopMovement();
        if (reducedMotion.isChecked() || !ValueAnimator.areAnimatorsEnabled()) return;
        movement = ValueAnimator.ofFloat(0f, 1f);
        movement.setDuration(3600);
        movement.setRepeatMode(ValueAnimator.REVERSE);
        movement.setRepeatCount(ValueAnimator.INFINITE);
        movement.addUpdateListener(animation -> {
            scene.walk = (float) animation.getAnimatedValue();
            scene.invalidate();
        });
        movement.start();
    }

    private void stopMovement() {
        if (movement != null) {
            movement.cancel();
            movement = null;
        }
        scene.walk = 0;
        scene.invalidate();
    }

    private TextView text(LinearLayout page, String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(INK);
        view.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setPadding(0, dp(8), 0, dp(8));
        page.addView(view);
        return view;
    }

    private Button button(LinearLayout page, String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setTextColor(INK);
        button.setTextSize(14);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(RAISED);
        fill.setCornerRadius(0);
        fill.setStroke(dp(1), BORDER);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x55f6ce79), fill, null));
        button.setOnClickListener(view -> action.run());
        page.addView(button);
        return button;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class RoomScene extends View {
        private final Bitmap room = BitmapFactory.decodeResource(getResources(), R.drawable.bookworm_room);
        private final Bitmap worm = BitmapFactory.decodeResource(getResources(), R.drawable.bookworm_sprite);
        private final Rect frame = new Rect(0, 0, worm.getWidth() / 3, worm.getHeight() / 2);
        private final RectF roomBounds = new RectF(0, 0, 390, 164);
        private final RectF wormBounds = new RectF();
        private final Paint paint = new Paint();
        private final int[] spineColors = {0xffbb6b54, 0xff57968c, 0xff916eab, 0xffc6a252, 0xff9b4f5b};
        int spines;
        float walk;

        RoomScene() {
            super(ReadingRoomActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setFilterBitmap(false);
            int outfit = getIntent().getIntExtra(OUTFIT_EXTRA, 0);
            int requiredBooks = outfit == 1 ? 1 : outfit == 2 ? 5 : outfit == 3 ? 10 : 0;
            if (books.size() >= requiredBooks && outfit >= 1 && outfit <= 3) {
                int column = outfit == 2 ? 2 : outfit == 3 ? 1 : 0;
                frame.offset(column * frame.width(), frame.height());
            }
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            setMeasuredDimension(width, Math.round(width * 164f / 390f));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 390f, getHeight() / 164f);
            paint.setColor(0xff142b28);
            canvas.drawBitmap(room, null, roomBounds, paint);
            for (int i = 0; i < spines; i++) {
                int x = 165 + (i % 12) * 15;
                int bottom = i < 12 ? 55 : 96;
                int top = bottom - 19 - (i * 3 % 10);
                paint.setColor(spineColors[i % spineColors.length]);
                canvas.drawRect(x, top, x + 12, bottom, paint);
                paint.setColor(0xffead6a5);
                canvas.drawRect(x + 2, top + 4, x + 10, top + 6, paint);
            }
            float x = 65 + 64 * walk;
            float y = 99 - (float) Math.sin(walk * Math.PI * 6) * 2;
            wormBounds.set(x, y, x + 60, y + 52);
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(worm, frame, wormBounds, paint);
            canvas.restore();
        }
    }
}
