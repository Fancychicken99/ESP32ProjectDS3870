package edu.tntech.ds3870.rsvpreaders;
import android.Manifest;import android.app.Activity;import android.bluetooth.*;import android.bluetooth.le.*;import android.content.*;import android.content.pm.PackageManager;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.net.Uri;import android.os.*;import android.provider.OpenableColumns;import android.widget.*;import java.io.*;import java.util.*;
public class MainActivity extends Activity{
 static final int PICK=10,BLE=11,RED=0xffe34b5f;
 static final int INK=0xfff4e5c4,MUTED=0xffc2d1b0,BORDER=0xff91a275,GOLD=0xfff6ce79,PANEL=0xff142b26,RAISED=0xff1f3a30;
 BluetoothAdapter a;BluetoothLeScanner scanner;BluetoothGatt gatt;boolean scanning;Map<String,BluetoothDevice> found=new LinkedHashMap<>();LinearLayout devices;TextView connection,bookLabel,paceLabel;SeekBar pace;Spinner outfit;LinearLayout swatches;int focusColor=RED;
 final BookUpload upload = new BookUpload();
 final ReaderExtras extras = new ReaderExtras(this);
 BookLibrary library;
 XpLedger xpLedger;
 FinishedBooks finishedBooks;
 BookLibrary.Entry selectedBook;
 Button chooseBook;
 Button readBook;
 Button importBook;
 final java.util.concurrent.ExecutorService documentWorker =
     java.util.concurrent.Executors.newSingleThreadExecutor();
 final java.util.concurrent.ExecutorService websiteWorker =
     java.util.concurrent.Executors.newSingleThreadExecutor();
 Button sendBook;
 TextView uploadStatus;
 ProgressBar uploadProgress;
 TextView uploadPercent;
 static final UUID CONTROL = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a2");
 static final UUID STORAGE = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a3");
 static final UUID XP_BATCH = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a4");
 static final UUID XP_ACK = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a5");
 static final UUID FINISHED = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a6");
 static final UUID FINISHED_ACK = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a7");
 LinearLayout playbackButtons;
 FocusColorWheel colorWheel;
 TextView playbackStatus;
 TextView profileStatus;
 TextView companionProgress;
 TextView companionStats;
 TextView companionAchievements;
 TextView commandStatus;
 TextView storageStatus;
 Button checkStorage;
 Button syncXp;
 Button syncFinished;
 TextView finishedStatus;
 int receivedCompletions, processedCompletions;
 TextView xpStatus, xpTotal;
 Spinner fontPicker, sizePicker;
 Spinner contextPicker;
 Button applyProfile;
 BluetoothGattCharacteristic control;
 BluetoothGattCharacteristic storage;
 BluetoothGattCharacteristic xpBatch, xpAck;
 BluetoothGattCharacteristic finishedBatch, finishedAck;
 boolean controlBusy;
 final Handler controlHandler = new Handler(Looper.getMainLooper());
 final Runnable controlTimeout = () -> {
  TextView target = commandStatus;
  closeReader();
  connection.setText("Reader disconnected");
  target.setText("No response from reader. Reconnect before retrying.");
 };
 android.content.SharedPreferences prefs(){return getPreferences(0);}int dp(float n){return(int)(n*getResources().getDisplayMetrics().density+.5f);}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(0xff102720);getWindow().setNavigationBarColor(0xff102720);BluetoothManager m=getSystemService(BluetoothManager.class);a=m==null?null:m.getAdapter();library=new BookLibrary(getFilesDir());xpLedger=new XpLedger(this);finishedBooks=new FinishedBooks(this);build();restore();restoreLibrary();}
 TextView txt(LinearLayout p,String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);if(color==0xff16243a||color==Color.BLACK||color==Color.WHITE)color=INK;else if(color==0xff617089||color==0xff53627a||color==0xff587099)color=MUTED;else if(color==0xff557099)color=GOLD;t.setTextColor(color);t.setTypeface(Typeface.MONOSPACE,bold?Typeface.BOLD:Typeface.NORMAL);p.addView(t);return t;}
 Button btn(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(INK);b.setTextSize(14);b.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);b.setMinHeight(dp(52));GradientDrawable fill=new GradientDrawable();fill.setColor(RAISED);fill.setCornerRadius(0);fill.setStroke(dp(1),BORDER);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x55f6ce79),fill,null));return b;}
 LinearLayout card(LinearLayout p,String title){LinearLayout c=new LinearLayout(this);c.setOrientation(1);c.setPadding(dp(12),dp(10),dp(12),dp(12));GradientDrawable bg=new GradientDrawable();bg.setColor(PANEL);bg.setCornerRadius(0);bg.setStroke(dp(2),BORDER);c.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(14),0,0);p.addView(c,lp);TextView h=txt(c,title,12,GOLD,true);h.setPadding(dp(10),dp(6),dp(10),dp(6));h.setBackgroundColor(0xff2b4937);return c;}
 void build(){LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff2c5249,0xff263e33,0xff142b28}));setContentView(root);ScrollView s=new ScrollView(this);s.setFillViewport(true);s.setBackgroundColor(Color.TRANSPARENT);LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(20),dp(18),dp(20),dp(28));s.addView(p);root.addView(s,new LinearLayout.LayoutParams(-1,0,1));LinearLayout playbackDock=new LinearLayout(this);playbackDock.setOrientation(LinearLayout.VERTICAL);playbackDock.setPadding(dp(12),dp(6),dp(12),dp(8));GradientDrawable dock=new GradientDrawable();dock.setColor(PANEL);dock.setCornerRadius(0);dock.setStroke(dp(2),BORDER);playbackDock.setBackground(dock);root.addView(playbackDock,new LinearLayout.LayoutParams(-1,-2));txt(playbackDock,"PLAYBACK",12,GOLD,true);playbackButtons=new LinearLayout(this);playbackButtons.setOrientation(LinearLayout.HORIZONTAL);addPlaybackButton("←",6);addPlaybackButton("Play",1);addPlaybackButton("Pause",2);addPlaybackButton("Reverse",5);addPlaybackButton("→",7);playbackDock.addView(playbackButtons);playbackStatus=txt(playbackDock,"Connect and upload a book to begin.",13,0xff53627a,false);playbackStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);txt(p,"DS3870 MOBILE COMPANION",12,0xff58708f,true);txt(p,"RSVP Reader",30,GOLD,true);txt(p,"Prepare a story, profile, and companion.",15,MUTED,false);
 LinearLayout c=card(p,"01  READER");connection=txt(c,"Reader not connected",16,0xff16243a,true);Button b=btn("Find nearby readers");c.addView(b);b.setOnClickListener(v->scan());devices=new LinearLayout(this);devices.setOrientation(1);c.addView(devices);
 extras.addConnection(c);
 LinearLayout readerDetails=expandable(c,"Reader details");
 c.removeView(b);readerDetails.addView(b);
 checkStorage=btn("Check reader storage");readerDetails.addView(checkStorage);
 checkStorage.setOnClickListener(v -> readStorage());
 storageStatus=txt(readerDetails,"Connect to check reader storage.",13,0xff53627a,false);
 storageStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
 c=card(p,"02  LIBRARY");bookLabel=txt(c,"No book selected",15,0xff16243a,true);
 chooseBook=btn("Choose from library");
 c.addView(chooseBook);
 chooseBook.setOnClickListener(v -> showLibrary());
 readBook=btn("Read on phone");
 c.addView(readBook);
 readBook.setOnClickListener(v -> readOnPhone());
 importBook=btn("Import a document");c.addView(importBook);importBook.setOnClickListener(v->pick());
 sendBook=btn("Upload to reader");
 c.addView(sendBook);
 sendBook.setEnabled(false);
 sendBook.setOnClickListener(v -> sendSelectedBook());
 extras.addLibrary(c);
 uploadStatus=txt(c,"",13,0xff53627a,false);
 uploadStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
 uploadProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
 uploadProgress.setMax(100);
 uploadProgress.setContentDescription("Book upload progress");
 uploadProgress.setVisibility(android.view.View.GONE);
 c.addView(uploadProgress, new LinearLayout.LayoutParams(-1, dp(16)));
 uploadPercent = txt(c, "", 14, MUTED, false);
 uploadPercent.setVisibility(android.view.View.GONE);
 extras.addLibraryStatus(c);
 updateReaderButtons();
 c=card(p,"03  READING PROFILE");paceLabel=txt(c,"300 words per minute",15,0xff16243a,true);c=expandable(c,"Edit reading profile");pace=new SeekBar(this);pace.setMax(24);c.addView(pace);pace.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar x,int n,boolean u){int w=100+n*25;paceLabel.setText(w+" words per minute");prefs().edit().putInt("pace",w).apply();}public void onStartTrackingTouch(SeekBar x){}public void onStopTrackingTouch(SeekBar x){}});
 txt(c,"Focus letter color",14,0xff53627a,true);
 addFocusSwatches(c);
 fontPicker = addProfilePicker(c, "Font", new String[]{"Arimo", "Gelasio", "Tinos", "Open Sans", "Roboto"}, "reader_font", 3);
 sizePicker = addProfilePicker(c, "Text size", new String[]{"Small", "Medium", "Large"}, "reader_size", 1);
 contextPicker = addProfilePicker(c, "Surrounding text",
     new String[]{"Beside word", "Off", "Beside word when paused",
         "Top and bottom lines", "Top and bottom lines when paused"}, "reader_context", 0);
 extras.addProfile(c);
 applyProfile = btn("Apply profile to reader");
 applyProfile.setEnabled(false);
 applyProfile.setOnClickListener(v -> sendReaderCommand(currentProfile().controlPacket(), profileStatus));
 c.addView(applyProfile);
 profileStatus = txt(c, "Your selections are saved on this phone.", 13, 0xff53627a, false);
 profileStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
 c=card(p,"04  COMPANION");
 b=btn("Open Bookworm’s reading room");c.addView(b);
 b.setOnClickListener(v -> startActivity(new Intent(this, ReadingRoomActivity.class)
     .putExtra(ReadingRoomActivity.OUTFIT_EXTRA, prefs().getInt("outfit", 0))));
 c=expandable(c,"Outfits and achievements");
 txt(c,"Choose an outfit. Earn gear by reading.",14,MUTED,false);outfit=new Spinner(this);outfit.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Classic reader","Explorer — finish 1 book","Cozy night — finish 5 books","Golden star — finish 10 books"}));c.addView(outfit);companionProgress=txt(c,"",14,GOLD,true);b=btn("Equip outfit");c.addView(b);b.setOnClickListener(v->equipSelectedOutfit());
 companionStats=txt(c,"",14,INK,false);companionStats.setPadding(0,dp(12),0,0);
 txt(c,"ACHIEVEMENTS",12,GOLD,true).setPadding(0,dp(12),0,dp(4));companionAchievements=txt(c,"",13,MUTED,false);
 refreshCompanionProgress();
 c=card(p,"05  CHECK IN");
 xpTotal=txt(c,"",16,0xff16243a,true);
 updateXpTotal();
 syncXp=btn("Sync reading XP");c.addView(syncXp);
 syncXp.setOnClickListener(v -> syncReadingXp());
 xpStatus=txt(c,"Connect to start a check-in.",13,0xff53627a,false);
 xpStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
 syncFinished=btn("Sync finished books");c.addView(syncFinished);
 syncFinished.setOnClickListener(v -> syncFinishedBooks());
 finishedStatus=txt(c,"Connect to sync completed reading.",13,0xff53627a,false);
 finishedStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
 c=expandable(c,"History and website sync");
 b=btn("View finished books");c.addView(b);
 b.setOnClickListener(v -> showFinishedBooks());
 Button syncWebsite = btn("Sign in and upload finished books");
 c.addView(syncWebsite);
 TextView websiteStatus = txt(c, "Upload books saved on this phone to your RSVP Reader account.",
     13, 0xff53627a, false);
 websiteStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
 syncWebsite.setOnClickListener(v -> {
  syncWebsite.setEnabled(false);
  websiteWorker.execute(() -> {
   List<FinishedBooks.FinishedBook> books;
   try {
    books = finishedBooks.books();
   } catch (android.database.SQLException error) {
    runOnUiThread(() -> {
     websiteStatus.setText("Could not read saved books. Try again.");
     syncWebsite.setEnabled(true);
    });
    return;
   }
   runOnUiThread(() -> {
    if (isFinishing() || isDestroyed()) return;
    if (books.isEmpty()) {
     websiteStatus.setText("No finished books saved on this phone.");
     syncWebsite.setEnabled(true);
     return;
    }
    websiteStatus.setText("Opening website sign-in…");
    WebsiteSync.start(this, websiteWorker, books, result -> {
     if (isFinishing() || isDestroyed()) return;
     websiteStatus.setText(result);
     syncWebsite.setEnabled(true);
    });
   });
  });
 });
 updateReaderButtons();
 }
 LinearLayout expandable(LinearLayout parent, String label) {
  Button toggle=btn(label+" ▾");
  LinearLayout content=new LinearLayout(this);
  content.setOrientation(LinearLayout.VERTICAL);
  content.setVisibility(android.view.View.GONE);
  toggle.setContentDescription(label+", collapsed");
  toggle.setOnClickListener(view -> {
   boolean expanded=content.getVisibility()!=android.view.View.VISIBLE;
   content.setVisibility(expanded?android.view.View.VISIBLE:android.view.View.GONE);
   toggle.setText(label+(expanded?" ▴":" ▾"));
   toggle.setContentDescription(label+(expanded?", expanded":", collapsed"));
  });
  parent.addView(toggle);parent.addView(content);
  return content;
 }
 void addFocusSwatches(LinearLayout parent) {
  colorWheel = new FocusColorWheel(this, focusColor, color -> {
   focusColor = color;
   prefs().edit().putInt("focus", color).apply();
   updateSwatches();
  });
  LinearLayout.LayoutParams wheelSize = new LinearLayout.LayoutParams(-1, dp(220));
  wheelSize.gravity = android.view.Gravity.CENTER_HORIZONTAL;
  parent.addView(colorWheel, wheelSize);
  swatches = new LinearLayout(this);
  String[] names = {"Red", "Blue", "Green", "Purple"};
  int[] colors = {RED, 0xff2878e3, 0xff16865b, 0xff713dc4};
  for (int i = 0; i < colors.length; i++) {
   int color = colors[i];
   Button swatch = btn(names[i]);
   swatch.setTag(color);
   swatch.setPadding(0, 0, 0, 0);
   swatch.setTextSize(12);
   swatch.setTextColor(Color.luminance(color) > 0.179f ? Color.BLACK : Color.WHITE);
   LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(48), 1);
   size.setMargins(dp(2), 0, dp(2), 0);
   swatches.addView(swatch, size);
   swatch.setOnClickListener(view -> {
    focusColor = color;
    prefs().edit().putInt("focus", color).apply();
    updateSwatches();
   });
  }
  parent.addView(swatches);
 }

 void updateSwatches() {
  for (int i = 0; i < swatches.getChildCount(); i++) {
   Button swatch = (Button) swatches.getChildAt(i);
   int color = (Integer) swatch.getTag();
   boolean selected = color == focusColor;
   swatch.setSelected(selected);
   swatch.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
   GradientDrawable fill = new GradientDrawable();
   fill.setColor(color);
   fill.setCornerRadius(0);
   fill.setStroke(dp(selected ? 3 : 1), selected ? GOLD : BORDER);
   swatch.setBackground(new android.graphics.drawable.RippleDrawable(
     android.content.res.ColorStateList.valueOf(0x33000000), fill, null));
  }
  if (colorWheel != null) colorWheel.setColor(focusColor);
 }

 Spinner addProfilePicker(LinearLayout parent, String label, String[] options,
                          String key, int defaultValue) {
  TextView caption = txt(parent, label, 14, 0xff53627a, true);
  Spinner picker = new Spinner(this);
  picker.setId(android.view.View.generateViewId());
  caption.setLabelFor(picker.getId());
  ArrayAdapter<String> adapter = new ArrayAdapter<>(
      this, android.R.layout.simple_spinner_item, options);
  adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
  picker.setAdapter(adapter);
  picker.setMinimumHeight(dp(48));
  int saved = prefs().getInt(key, defaultValue);
  picker.setSelection(saved >= 0 && saved < options.length ? saved : defaultValue);
  picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
   @Override public void onItemSelected(AdapterView<?> view, android.view.View row, int index, long id) {
    prefs().edit().putInt(key, index).apply();
   }
   @Override public void onNothingSelected(AdapterView<?> view) {}
  });
  parent.addView(picker);
  return picker;
 }

 ReaderProfile currentProfile() {
  return new ReaderProfile(fontPicker.getSelectedItemPosition(), sizePicker.getSelectedItemPosition(),
      100 + pace.getProgress() * 25, focusColor, contextPicker.getSelectedItemPosition());
 }
 int currentWpm() { return 100 + pace.getProgress() * 25; }
 void restore(){focusColor=prefs().getInt("focus",RED);updateSwatches();int w=prefs().getInt("pace",300);pace.setProgress(Math.max(0,Math.min(24,(w-100)/25)));paceLabel.setText((100 + pace.getProgress() * 25) + " words per minute");outfit.setSelection(prefs().getInt("outfit",0));}

 void restoreLibrary() {
  String saved = prefs().getString("selected_book", "");
  List<BookLibrary.Entry> books = library.entries();
  BookLibrary.Entry initial = books.isEmpty() ? null : books.get(0);
  for (BookLibrary.Entry book : books) {
   if (book.id.equals(saved)) {
    initial = book;
    break;
   }
  }
  File previous = new File(getFilesDir(), "book.txt");
  if (!prefs().getBoolean("library_imported_previous_book", false) && previous.isFile()) {
   try (InputStream input = new FileInputStream(previous)) {
    BookLibrary.Entry migrated = library.importBook(input, prefs().getString("book", "Saved book"));
    if (initial == null) initial = migrated;
    prefs().edit().putBoolean("library_imported_previous_book", true).apply();
   } catch (IOException error) {
    uploadStatus.setText("Could not move the previously saved book into the library.");
   }
  }
  chooseBook.setEnabled(initial != null);
  if (initial != null) selectBook(initial);
 }

 void selectBook(BookLibrary.Entry book) {
  selectedBook = book;
  bookLabel.setText(book.title);
  prefs().edit().putString("selected_book", book.id).apply();
  extras.selected();
  updateReaderButtons();
 }

 void showLibrary() {
  extras.showLibrary();
 }

 void readOnPhone() {
  if (selectedBook == null) return;
  String text;
  try {
   text = new String(java.nio.file.Files.readAllBytes(selectedBook.file.toPath()),
       java.nio.charset.StandardCharsets.UTF_8);
  } catch (IOException error) {
   uploadStatus.setText("Could not open the saved book.");
   return;
  }

  ScrollView scroll = new ScrollView(this);
  LinearLayout body = new LinearLayout(this);
  body.setOrientation(LinearLayout.VERTICAL);
  body.setPadding(dp(24), dp(8), dp(24), dp(16));
  scroll.addView(body);
  for (int start = 0; start < text.length(); ) {
   int end = Math.min(start + 1200, text.length());
   if (end < text.length()) {
    // Bound the size of each TalkBack reading stop while preserving the text.
    int split = text.lastIndexOf('\n', end - 1);
    if (split < start + 600) split = text.lastIndexOf(' ', end - 1);
    if (split >= start + 600) end = split + 1;
    if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
   }
   TextView section = txt(body, text.substring(start, end), 18, Color.BLACK, false);
   section.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
   section.setLineSpacing(dp(4), 1f);
   section.setPadding(0, 0, 0, dp(12));
   start = end;
  }
  new android.app.AlertDialog.Builder(this)
      .setTitle(selectedBook.title)
      .setView(scroll)
      .setPositiveButton("Close", null)
      .show();
 }

 void pick() {
  Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
  intent.addCategory(Intent.CATEGORY_OPENABLE);
  intent.setType("*/*");
  intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
      "text/plain", "application/pdf", "application/epub+zip",
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      "application/octet-stream", "application/zip"});
  startActivityForResult(intent, PICK);
 }
 @Override protected void onActivityResult(int request, int result, Intent data) {
  super.onActivityResult(request, result, data);
  if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
  Uri uri = data.getData();
  importBook.setEnabled(false);
  uploadStatus.setText("Extracting text on this phone…");
  documentWorker.execute(() -> {
   try (InputStream input = getContentResolver().openInputStream(uri)) {
    if (input == null) throw new IOException("Could not open the selected file.");
    String title = bookTitle(uri);
    DocumentImport.Result document = DocumentImport.convert(getApplicationContext(),
        input, title, getContentResolver().getType(uri));
    runOnUiThread(() -> previewDocument(title, document));
   } catch (IOException | RuntimeException error) {
    runOnUiThread(() -> finishDocumentImport(error.getMessage() == null
        ? "Could not convert this document." : error.getMessage()));
   }
  });
 }

 void previewDocument(String title, DocumentImport.Result document) {
  if (isFinishing() || isDestroyed()) return;
  int count = document.parts.size();
  String summary = count == 1 ? "One reader file" : count + " reader parts";
  int shown = Math.min(900, document.text.length());
  String preview = document.text.substring(0, shown);
  if (shown < document.text.length()) preview += "…";
  new android.app.AlertDialog.Builder(this)
      .setTitle(title)
      .setMessage(summary + " · " + document.text.length() + " converted bytes\n\n" + preview)
      .setNegativeButton("Cancel", (dialog, which) -> finishDocumentImport("Import cancelled."))
      .setOnCancelListener(dialog -> finishDocumentImport("Import cancelled."))
      .setPositiveButton("Save to library", (dialog, which) -> saveDocument(title, document))
      .show();
 }

 void saveDocument(String title, DocumentImport.Result document) {
  uploadStatus.setText("Saving to library…");
  documentWorker.execute(() -> {
   try {
    BookLibrary.Entry first = null;
    int count = document.parts.size();
    for (int i = 0; i < count; i++) {
     if (Thread.currentThread().isInterrupted()) return;
     String label = count == 1 ? title : String.format(Locale.ROOT, "%s · Part %02d of %02d",
         title, i + 1, count);
     byte[] bytes = document.parts.get(i).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
     BookLibrary.Entry saved = library.importBook(new ByteArrayInputStream(bytes), label);
     if (i == 0) first = saved;
    }
    if (count > 1) finishedBooks.rememberDocument(title, document);
    BookLibrary.Entry selected = first;
    runOnUiThread(() -> {
     if (isFinishing() || isDestroyed()) return;
     selectBook(selected);
     finishDocumentImport("Saved to library.");
    });
   } catch (IOException | android.database.SQLException error) {
    runOnUiThread(() -> finishDocumentImport("Could not finish saving the book. Retry the import."));
   }
  });
 }

 void finishDocumentImport(String message) {
  if (isFinishing() || isDestroyed()) return;
  importBook.setEnabled(true);
  chooseBook.setEnabled(!library.entries().isEmpty());
  uploadStatus.setText(message);
 }

 String bookTitle(Uri uri) {
  try (android.database.Cursor cursor = getContentResolver().query(
      uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
   if (cursor != null && cursor.moveToFirst()) {
    String name = cursor.getString(0);
    if (name != null && !name.trim().isEmpty()) return name;
   }
  } catch (RuntimeException ignored) {
   // Some document providers return a stream without display metadata.
  }
  String last = uri.getLastPathSegment();
  return last == null ? "Imported document" : last;
 }
 String[] perms(){return Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};}boolean allowed(){for(String x:perms())if(checkSelfPermission(x)!=PackageManager.PERMISSION_GRANTED)return false;return true;}
 void scan(){if(a==null||!getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)){connection.setText("BLE unavailable");return;}if(!a.isEnabled()){startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));return;}if(!allowed()){requestPermissions(perms(),BLE);return;}scanner=a.getBluetoothLeScanner();if(scanner==null)return;found.clear();devices.removeAllViews();scanning=true;connection.setText("Scanning...");scanner.startScan(Collections.singletonList(
     new ScanFilter.Builder().setServiceUuid(new ParcelUuid(BookUpload.SERVICE)).build()),
     new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);devices.postDelayed(this::stopScan,10000);}
 ScanCallback cb=new ScanCallback(){public void onScanResult(int t,ScanResult r){BluetoothDevice d=r.getDevice();String addr;try{addr=d.getAddress();}catch(SecurityException e){return;}if(found.containsKey(addr))return;found.put(addr,d);String n;try{n=d.getName();}catch(SecurityException e){n=null;}if(n==null||n.isEmpty())n="BLE reader";Button b=btn(n+" - "+addr);devices.addView(b);b.setOnClickListener(v->connect(d));}public void onScanFailed(int e){scanning=false;connection.setText("BLE scan failed: "+e);}};
 void stopScan(){if(scanner!=null&&scanning&&allowed())try{scanner.stopScan(cb);}catch(SecurityException ignored){}scanning=false;if(found.isEmpty())connection.setText("No BLE devices found. Power on reader and retry.");}
 void connect(BluetoothDevice d){if(!allowed())return;stopScan();closeReader();try{connection.setText("Connecting...");gatt=d.connectGatt(this,false,gattCb,BluetoothDevice.TRANSPORT_LE);}catch(SecurityException e){connection.setText("Bluetooth permission required");}}

 void closeReader() {
  extras.close();
  BluetoothGatt previous = gatt;
  gatt = null;
  control = null;
  storage = null;
  xpBatch = xpAck = null;
  finishedBatch = finishedAck = null;
  storageStatus.setText("Connect to check reader storage.");
  xpStatus.setText("Connect to start a check-in.");
  finishedStatus.setText("Connect to sync completed reading.");
  controlBusy = false;
  commandStatus = null;
  controlHandler.removeCallbacks(controlTimeout);
  upload.stop("Reader disconnected.");
  if (previous != null) previous.close();
  updateReaderButtons();
 }

 void addPlaybackButton(String name, int opcode) {
  String symbol = opcode == 1 ? "\u25b6" : opcode == 2 ? "\u2161"
      : opcode == 5 ? "\u25c0\u25c0" : name;
  Button button = btn(symbol);
  button.setContentDescription(opcode == 1 ? "Play" : opcode == 2 ? "Pause"
      : opcode == 5 ? "Reverse reading direction" : opcode == 6
      ? "Previous word and pause" : "Next word and pause");
  button.setSingleLine(true);
  playbackButtons.setBaselineAligned(false);
  button.setPadding(dp(2), 0, dp(2), 0);
  button.setTextSize(16);
  button.setMinHeight(dp(64));
  LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, dp(64), 1);
  layout.setMargins(dp(3), dp(4), dp(3), dp(4));
  playbackButtons.addView(button, layout);
  button.setOnClickListener(view -> sendReaderCommand(new byte[]{(byte) opcode}, playbackStatus));
 }

 void updateReaderButtons() {
  boolean idle = gatt != null && !controlBusy && !upload.busy();
  available(sendBook, gatt != null && selectedBook != null && BookUpload.find(gatt) != null, idle);
  available(readBook, selectedBook != null, true);
  available(chooseBook, !library.entries().isEmpty(), chooseBook.isEnabled());
  boolean playbackAvailable = control != null && extras.hasLoadedBook();
  playbackButtons.setVisibility(playbackAvailable ? android.view.View.VISIBLE : android.view.View.GONE);
  for (int i = 0; i < playbackButtons.getChildCount(); i++) {
   playbackButtons.getChildAt(i).setEnabled(idle && control != null);
  }
  available(applyProfile, playbackAvailable, idle);
  available(checkStorage, storage != null, idle);
  available(syncXp, xpBatch != null && xpAck != null, idle);
  available(syncFinished, finishedBatch != null && finishedAck != null, idle);
  extras.update(idle);
 }

 static void available(Button button, boolean available, boolean idle) {
  if (button == null) return;
  button.setVisibility(available ? android.view.View.VISIBLE : android.view.View.GONE);
  button.setEnabled(available && idle);
 }

 void syncFinishedBooks() {
  if (gatt == null || finishedBatch == null || finishedAck == null || controlBusy || upload.busy()) return;
  controlBusy = true;
  commandStatus = finishedStatus;
  receivedCompletions = processedCompletions = 0;
  updateReaderButtons();
  finishedStatus.setText("Checking finished books…");
  readNextCompletion();
 }

 void readNextCompletion() {
  controlHandler.removeCallbacks(controlTimeout);
  if (gatt.readCharacteristic(finishedBatch)) {
   controlHandler.postDelayed(controlTimeout, 8000);
  } else {
   finishPlaybackCommand("Could not read finished books. Retry to continue.");
  }
 }

 void receiveCompletion(byte[] value, int status) {
  if (status == BluetoothGatt.GATT_SUCCESS && FinishedBooks.Completion.empty(value)) {
   finishCompletionSync();
   return;
  }
  FinishedBooks.Completion completion = status == BluetoothGatt.GATT_SUCCESS
      ? FinishedBooks.Completion.parse(value) : null;
  if (completion == null) {
   finishPlaybackCommand("Could not verify the reader's completion record.");
   return;
  }
  try {
   if (finishedBooks.save(completion)) receivedCompletions++;
  } catch (android.database.SQLException error) {
   finishPlaybackCommand("Could not save the completion. The reader kept it.");
   return;
  }
  controlHandler.removeCallbacks(controlTimeout);
  if (BookUpload.writeWithResponse(gatt, finishedAck, completion.acknowledgement())) {
   controlHandler.postDelayed(controlTimeout, 8000);
  } else {
   finishPlaybackCommand("Completion saved. Retry to confirm with the reader.");
  }
 }

 void finishCompletionSync() {
  refreshCompanionProgress();
  if (receivedCompletions == 0) {
   finishPlaybackCommand("No new reading records.");
  } else if (receivedCompletions == 1) {
   finishPlaybackCommand("One new reading record saved.");
  } else {
   finishPlaybackCommand(receivedCompletions + " new reading records saved.");
  }
 }

 int outfitUnlockRequirement(int selection) {
  if (selection <= 0) return 0;
  if (selection == 1) return 1;
  if (selection == 2) return 5;
  return 10;
 }

 void equipSelectedOutfit() {
  int selection = outfit.getSelectedItemPosition();
  int finished = 0;
  try { finished = finishedBooks.books().size(); }
  catch (android.database.SQLException error) {
   companionProgress.setText("Reading rewards are unavailable right now.");
   return;
  }
  int needed = outfitUnlockRequirement(selection);
  if (finished < needed) {
   companionProgress.setText("Finish " + (needed - finished) + " more book"
       + (needed - finished == 1 ? "" : "s") + " to unlock this outfit.");
   outfit.setSelection(prefs().getInt("outfit", 0));
   return;
  }
  prefs().edit().putInt("outfit", selection).apply();
  companionProgress.setText("Equipped: " + new String[]{"Classic reader", "Explorer", "Cozy night", "Golden star"}[selection]);
  Toast.makeText(this, "Outfit equipped", Toast.LENGTH_SHORT).show();
 }

 void refreshCompanionProgress() {
  if (companionStats == null || companionAchievements == null) return;
  try {
   List<FinishedBooks.FinishedBook> books = finishedBooks.books();
   int count = books.size();
   long seconds = 0;
   for (FinishedBooks.FinishedBook book : books) seconds += book.seconds;
   long xp = xpLedger.total();
   companionStats.setText("BOOKS FINISHED  " + count + "\nREADING TIME  "
       + (seconds / 3600) + "h " + ((seconds / 60) % 60) + "m\nEXPERIENCE  " + xp + " XP");
   companionAchievements.setText(achievementLine("First chapter", count >= 1, "Finish your first book") + "\n"
       + achievementLine("Bookworm", count >= 5, "Finish 5 books") + "\n"
       + achievementLine("One hour in", seconds >= 3600, "Read for 1 active hour") + "\n"
       + achievementLine("Shelf builder", count >= 10, "Finish 10 books"));
   int selected = Math.min(3, Math.max(0, prefs().getInt("outfit", 0)));
   if (count < outfitUnlockRequirement(selected)) selected = 0;
   outfit.setSelection(selected);
   String[] labels = {"Classic reader", "Explorer", "Cozy night", "Golden star"};
   int needed = outfitUnlockRequirement(selected);
   companionProgress.setText("Equipped: " + labels[selected] + "  ·  "
       + (selected == 3 ? "All outfits unlocked" : "Next outfit at " + outfitUnlockRequirement(selected + 1) + " books"));
  } catch (android.database.SQLException error) {
   companionStats.setText("Reading stats will appear after the first sync.");
   companionAchievements.setText("Finish a story on the reader to earn achievements.");
   companionProgress.setText("Classic reader equipped");
  }
 }

 String achievementLine(String name, boolean earned, String goal) {
  return (earned ? "[★] " : "[ ] ") + name + (earned ? " — earned" : " — " + goal);
 }

 void showFinishedBooks() {
  try {
   List<String> books = finishedBooks.descriptions();
   android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(this)
       .setTitle("Finished books").setPositiveButton("Close", null);
   if (books.isEmpty()) dialog.setMessage("Finish a book on the reader, then sync it here.");
   else dialog.setItems(books.toArray(new String[0]), null);
   dialog.show();
  } catch (android.database.SQLException error) {
   finishedStatus.setText("Could not open finished books.");
  }
 }

 void updateXpTotal() {
  try {
   long points = xpLedger.total();
   xpTotal.setText("Level " + (1 + points / 120) + " · " + points + " XP");
  } catch (android.database.SQLException error) {
   xpTotal.setText("Saved XP unavailable.");
  }
 }

 void syncReadingXp() {
  if (gatt == null || xpBatch == null || xpAck == null || controlBusy || upload.busy()) return;
  commandStatus = xpStatus;
  controlBusy = true;
  updateReaderButtons();
  xpStatus.setText("Checking pending XP…");
  if (gatt.readCharacteristic(xpBatch)) {
   controlHandler.postDelayed(controlTimeout, 8000);
  } else {
   finishPlaybackCommand("Could not start the XP check-in. Try reconnecting.");
  }
 }

 void receiveXpBatch(byte[] value, int status) {
  XpBatch batch = status == BluetoothGatt.GATT_SUCCESS ? XpBatch.parse(value) : null;
  if (batch == null) {
   finishPlaybackCommand("Could not read pending XP.");
  } else if (batch.points == 0) {
   finishPlaybackCommand("No pending XP to sync.");
  } else {
   try {
    xpLedger.save(batch);
   } catch (android.database.SQLException error) {
    finishPlaybackCommand("Could not save XP on the phone. The reader kept it.");
    return;
   }
   updateXpTotal();
   refreshCompanionProgress();
   if (BookUpload.writeWithResponse(gatt, xpAck, batch.acknowledgement())) {
    controlHandler.removeCallbacks(controlTimeout);
    controlHandler.postDelayed(controlTimeout, 8000);
   } else {
    finishPlaybackCommand("XP saved on phone. Retry to clear the reader's batch.");
   }
  }
 }

 void readStorage() {
  if (gatt == null || storage == null || controlBusy || upload.busy()) return;
  controlBusy = true;
  commandStatus = storageStatus;
  updateReaderButtons();
  storageStatus.setText("Checking reader storage…");
  if (gatt.readCharacteristic(storage)) {
   controlHandler.postDelayed(controlTimeout, 8000);
  } else {
   finishPlaybackCommand("Could not start the storage check. Try reconnecting.");
  }
 }

 String storageMessage(byte[] value, int status) {
  if (status != BluetoothGatt.GATT_SUCCESS || value.length != 10 || value[0] != 1) {
   return "Could not read storage from the reader.";
  }
  if (value[1] == 0) return "Storage unavailable. Uploaded books will be lost after a reset.";
  if (value[1] != 1) return "The reader could not measure storage. Try again.";
  java.nio.ByteBuffer packet = java.nio.ByteBuffer.wrap(value)
      .order(java.nio.ByteOrder.LITTLE_ENDIAN);
  long total = Integer.toUnsignedLong(packet.getInt(2));
  long free = Integer.toUnsignedLong(packet.getInt(6));
  if (total == 0 || free > total) return "The reader returned invalid storage information.";
  String checked = java.text.DateFormat.getDateTimeInstance(
      java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new Date());
  return android.text.format.Formatter.formatFileSize(this, free) + " free of "
      + android.text.format.Formatter.formatFileSize(this, total) + "\n"
      + android.text.format.Formatter.formatFileSize(this, total - free) + " used\n"
      + "Checked " + checked;
 }

 void sendReaderCommand(byte[] packet, TextView status) {
  if (gatt == null || control == null || controlBusy || upload.busy()) return;
  controlBusy = true;
  commandStatus = status;
  updateReaderButtons();
  status.setText("Sending to reader…");
  if (BookUpload.writeWithResponse(gatt, control, packet)) {
   controlHandler.postDelayed(controlTimeout, 8000);
  } else {
   if (status == profileStatus) extras.profileResponse(false);
   finishPlaybackCommand("Could not send the command. Try reconnecting.");
  }
 }

 void finishPlaybackCommand(String message) {
  controlHandler.removeCallbacks(controlTimeout);
  controlBusy = false;
  commandStatus.setText(message);
  commandStatus = null;
  updateReaderButtons();
 }

 void readReaderResponse(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
  if (extras.receive(g, c, value, status)) return;
  if (g == gatt && controlBusy && commandStatus == finishedStatus && FINISHED.equals(c.getUuid())) {
   receiveCompletion(value, status);
  } else if (g == gatt && controlBusy && commandStatus == finishedStatus && FINISHED_ACK.equals(c.getUuid())) {
   if (status != BluetoothGatt.GATT_SUCCESS || value.length != 1 || value[0] != 1) {
    finishPlaybackCommand("Completion saved. Retry to confirm with the reader.");
   } else if (++processedCompletions == 8) {
    finishCompletionSync();
   } else {
    readNextCompletion();
   }
  } else if (g == gatt && controlBusy && commandStatus == xpStatus && XP_BATCH.equals(c.getUuid())) {
   receiveXpBatch(value, status);
  } else if (g == gatt && controlBusy && commandStatus == xpStatus && XP_ACK.equals(c.getUuid())) {
   finishPlaybackCommand(status == BluetoothGatt.GATT_SUCCESS && value.length == 1 && value[0] == 1
       ? "Check-in complete." : "XP saved on phone. Retry to confirm with the reader.");
  } else if (g == gatt && controlBusy && commandStatus == storageStatus && STORAGE.equals(c.getUuid())) {
   finishPlaybackCommand(storageMessage(value, status));
  } else if (g == gatt && controlBusy && commandStatus != storageStatus && CONTROL.equals(c.getUuid())) {
   boolean accepted = status == BluetoothGatt.GATT_SUCCESS
       && value.length == 1 && value[0] == 1;
   boolean profile = commandStatus == profileStatus;
   finishPlaybackCommand(accepted
       ? (commandStatus == profileStatus ? "Profile accepted by reader." : "Playback command accepted.")
       : "Command unavailable. Check the reader firmware and upload a book.");
   if (profile) extras.profileResponse(accepted);
  } else {
   upload.read(g, c, value, status);
  }
 }

 void sendSelectedBook() {
  if (gatt == null || selectedBook == null || controlBusy || upload.busy()
      || BookUpload.find(gatt) == null) return;
  File file = selectedBook.file;
  if (!file.isFile() || file.length() == 0 || file.length() > BookUpload.MAX_BYTES) {
   uploadStatus.setText("Choose a nonempty plain-text file up to 128 KiB.");
   return;
  }
  try (FileInputStream in = new FileInputStream(file)) {
   byte[] bytes = new byte[(int) file.length()];
   new DataInputStream(in).readFully(bytes);
   uploadProgress.setProgress(0);
   uploadProgress.setVisibility(android.view.View.VISIBLE);
   uploadPercent.setText("0% transferred");
   uploadPercent.setVisibility(android.view.View.VISIBLE);
   try {
    finishedBooks.rememberTitle(bytes, selectedBook.title);
   } catch (android.database.SQLException ignored) {
    // The reader can still accept the book if its local title cannot be saved.
   }
   upload.start(gatt, bytes, currentProfile(), control != null, message -> {
    uploadStatus.setText(message);
    updateReaderButtons();
    if (!upload.busy() && upload.verified()) extras.applyTiming();
   }, percent -> {
    uploadProgress.setProgress(percent);
    extras.uploadProgress(percent);
   });
  } catch (IOException error) {
   uploadStatus.setText("Could not read the saved book.");
  }
 }

 BluetoothGattCallback gattCb = new BluetoothGattCallback() {
  @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
   runOnUiThread(() -> {
    if (g != gatt) return;
    if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
     connection.setText("Connected; discovering services…");
     if (!g.discoverServices()) connection.setText("Could not discover reader services.");
    } else {
     closeReader();
     connection.setText("Reader disconnected");
     playbackStatus.setText("Connect to use playback controls.");
    }
   });
  }
  @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
   runOnUiThread(() -> {
    if (g != gatt) return;
    boolean ready = status == BluetoothGatt.GATT_SUCCESS && BookUpload.find(g) != null;
    connection.setText(ready ? "Reader connected" : "Upload service unavailable.");
    BluetoothGattService service = ready ? g.getService(BookUpload.SERVICE) : null;
    control = service == null ? null : service.getCharacteristic(CONTROL);
    storage = service == null ? null : service.getCharacteristic(STORAGE);
    xpBatch = service == null ? null : service.getCharacteristic(XP_BATCH);
    xpAck = service == null ? null : service.getCharacteristic(XP_ACK);
    finishedBatch = service == null ? null : service.getCharacteristic(FINISHED);
    finishedAck = service == null ? null : service.getCharacteristic(FINISHED_ACK);
    finishedStatus.setText(finishedBatch == null || finishedAck == null
        ? "Finished book sync needs newer reader firmware."
        : "Sync to save books finished on this reader.");
    xpStatus.setText(xpBatch == null || xpAck == null ? "XP sync needs newer reader firmware."
        : "Sync to add reading XP to this phone.");
    storageStatus.setText(storage == null ? "Storage reporting needs newer reader firmware."
        : "Tap Check reader storage for the latest reading.");
    playbackStatus.setText(control == null ? "Playback controls need newer reader firmware."
        : "Upload a book, then use Reverse to change direction.");
    profileStatus.setText(control == null
        ? "This firmware accepts pace and focus color on upload."
        : "Upload with this profile, or apply it to a loaded book.");
    updateReaderButtons();
    if (ready) {
     prefs().edit().putString("last_reader", g.getDevice().getAddress()).apply();
     extras.connected(service);
    }
   });
  }
  @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
   runOnUiThread(() -> {
    if (g == gatt && controlBusy && commandStatus == finishedStatus && FINISHED_ACK.equals(c.getUuid())) {
     if (status != BluetoothGatt.GATT_SUCCESS || !g.readCharacteristic(c)) {
      finishPlaybackCommand("Completion saved. Retry to confirm with the reader.");
     }
    } else if (g == gatt && controlBusy && commandStatus == xpStatus && XP_ACK.equals(c.getUuid())) {
     if (status != BluetoothGatt.GATT_SUCCESS || !g.readCharacteristic(c)) {
      finishPlaybackCommand("XP saved on phone. Retry to confirm with the reader.");
     }
    } else if (g == gatt && controlBusy && CONTROL.equals(c.getUuid())) {
     if (status != BluetoothGatt.GATT_SUCCESS || !g.readCharacteristic(c)) {
      if (commandStatus == profileStatus) extras.profileResponse(false);
      finishPlaybackCommand("Could not verify the playback command. Try reconnecting.");
     }
    } else {
     upload.written(g, c, status);
    }
   });
  }
  @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
   runOnUiThread(() -> readReaderResponse(g, c, value, status));
  }
  @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
   byte[] value = c.getValue();
   byte[] packet = value == null ? new byte[0] : value.clone();
   runOnUiThread(() -> readReaderResponse(g, c, packet, status));
  }
 };
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] x){super.onRequestPermissionsResult(r,p,x);if(r==BLE){if(allowed())scan();else Toast.makeText(this,"Bluetooth permission required",1).show();}}
 @Override protected void onResume(){super.onResume();extras.startPolling();}
 @Override protected void onPause(){extras.stopPolling();super.onPause();}
 @Override protected void onDestroy(){extras.stopPolling();documentWorker.shutdownNow();websiteWorker.shutdownNow();closeReader();finishedBooks.close();xpLedger.close();if(scanner!=null&&scanning&&allowed())try{scanner.stopScan(cb);}catch(SecurityException ignored){}super.onDestroy();}
}
