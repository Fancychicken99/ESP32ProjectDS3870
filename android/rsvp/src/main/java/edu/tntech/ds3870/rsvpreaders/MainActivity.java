package edu.tntech.ds3870.rsvpreaders;
import android.Manifest;import android.app.Activity;import android.bluetooth.*;import android.bluetooth.le.*;import android.content.*;import android.content.pm.PackageManager;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.net.Uri;import android.os.*;import android.provider.OpenableColumns;import android.widget.*;import java.io.*;import java.util.*;
public class MainActivity extends Activity{
 static final int PICK=10,BLE=11,RED=0xffe34b5f; BluetoothAdapter a;BluetoothLeScanner scanner;BluetoothGatt gatt;boolean scanning;Map<String,BluetoothDevice> found=new LinkedHashMap<>();LinearLayout devices;TextView connection,bookLabel,paceLabel;SeekBar pace;Spinner outfit;LinearLayout swatches;int focusColor=RED;
 final BookUpload upload = new BookUpload();
 Button sendBook;
 TextView uploadStatus;
 android.content.SharedPreferences prefs(){return getPreferences(0);}int dp(float n){return(int)(n*getResources().getDisplayMetrics().density+.5f);}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(0xff101827);getWindow().setNavigationBarColor(0xff101827);BluetoothManager m=getSystemService(BluetoothManager.class);a=m==null?null:m.getAdapter();build();restore();}
 TextView txt(LinearLayout p,String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);p.addView(t);return t;}
 Button btn(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);return b;}
 LinearLayout card(LinearLayout p,String title){LinearLayout c=new LinearLayout(this);c.setOrientation(1);c.setPadding(dp(16),dp(14),dp(16),dp(14));GradientDrawable bg=new GradientDrawable();bg.setColor(Color.WHITE);bg.setCornerRadius(dp(14));c.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(14),0,0);p.addView(c,lp);TextView h=txt(c,title,11,0xff557099,true);h.setPadding(0,0,0,dp(8));return c;}
 void build(){ScrollView s=new ScrollView(this);s.setBackgroundColor(0xfff4f6fa);LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(20),dp(18),dp(20),dp(28));s.addView(p);setContentView(s);txt(p,"DS3870 MOBILE COMPANION",12,0xff58708f,true);txt(p,"RSVP Reader",30,0xff16243a,true);txt(p,"Prepare a story, profile, and companion.",15,0xff617089,false);
 LinearLayout c=card(p,"01  READER");connection=txt(c,"Reader not connected",16,0xff16243a,true);Button b=btn("Find nearby readers");c.addView(b);b.setOnClickListener(v->scan());devices=new LinearLayout(this);devices.setOrientation(1);c.addView(devices);
 c=card(p,"02  BOOK");bookLabel=txt(c,"No book selected",15,0xff16243a,true);b=btn("Choose a text file");c.addView(b);b.setOnClickListener(v->pick());sendBook=btn("Upload to reader");
 c.addView(sendBook);
 sendBook.setEnabled(false);
 sendBook.setOnClickListener(v -> sendSelectedBook());
 uploadStatus=txt(c,"Select a file and connect to the reader.",13,0xff53627a,false);
 c=card(p,"03  READING PROFILE");paceLabel=txt(c,"300 words per minute",15,0xff16243a,true);pace=new SeekBar(this);pace.setMax(24);c.addView(pace);pace.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar x,int n,boolean u){int w=100+n*25;paceLabel.setText(w+" words per minute");prefs().edit().putInt("pace",w).apply();}public void onStartTrackingTouch(SeekBar x){}public void onStopTrackingTouch(SeekBar x){}});
 txt(c,"Focus letter color",14,0xff53627a,true);
 addFocusSwatches(c);
 b=btn("Save profile on phone");c.addView(b);b.setOnClickListener(v->Toast.makeText(this,"Profile saved offline",0).show());
 c=card(p,"04  COMPANION");txt(c,"Choose an outfit.",14,0xff53627a,false);outfit=new Spinner(this);outfit.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Classic reader","Explorer","Cozy night","Golden star"}));c.addView(outfit);b=btn("Save companion outfit");c.addView(b);b.setOnClickListener(v->{prefs().edit().putInt("outfit",outfit.getSelectedItemPosition()).apply();Toast.makeText(this,"Outfit saved",0).show();});
 c=card(p,"05  SYNC");txt(c,"No completed sessions saved.",14,0xff53627a,false);txt(c,"Completion sync awaits reader BLE format.",13,0xff8a5b23,false);}
 void addFocusSwatches(LinearLayout parent) {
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
   fill.setCornerRadius(dp(8));
   if (selected) fill.setStroke(dp(3), 0xff16243a);
   swatch.setBackground(new android.graphics.drawable.RippleDrawable(
     android.content.res.ColorStateList.valueOf(0x33000000), fill, null));
  }
 }
 void restore(){focusColor=prefs().getInt("focus",RED);updateSwatches();int w=prefs().getInt("pace",300);pace.setProgress(Math.max(0,Math.min(24,(w-100)/25)));outfit.setSelection(prefs().getInt("outfit",0));if(new File(getFilesDir(),"book.txt").exists())bookLabel.setText(prefs().getString("book","Saved book")+" (offline)");}
 void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("text/*");startActivityForResult(i,PICK);}
 @Override protected void onActivityResult(int r,int result,Intent d){super.onActivityResult(r,result,d);if(r!=PICK||result!=RESULT_OK||d==null||d.getData()==null)return;Uri u=d.getData();try(InputStream in=getContentResolver().openInputStream(u);FileOutputStream out=new FileOutputStream(new File(getFilesDir(),"book.txt"))){if(in==null)throw new IOException("Cannot open file");byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);String name="Imported story.txt";try(android.database.Cursor c=getContentResolver().query(u,null,null,null,null)){if(c!=null&&c.moveToFirst()){int x=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(x>=0)name=c.getString(x);}}catch(Exception ignored){}prefs().edit().putString("book",name).apply();bookLabel.setText(name+" (offline)");Toast.makeText(this,"Book saved on phone",0).show();}catch(Exception e){Toast.makeText(this,"Could not save: "+e.getMessage(),1).show();}}
 String[] perms(){return Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};}boolean allowed(){for(String x:perms())if(checkSelfPermission(x)!=PackageManager.PERMISSION_GRANTED)return false;return true;}
 void scan(){if(a==null||!getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)){connection.setText("BLE unavailable");return;}if(!a.isEnabled()){startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));return;}if(!allowed()){requestPermissions(perms(),BLE);return;}scanner=a.getBluetoothLeScanner();if(scanner==null)return;found.clear();devices.removeAllViews();scanning=true;connection.setText("Scanning...");scanner.startScan(Collections.singletonList(
     new ScanFilter.Builder().setServiceUuid(new ParcelUuid(BookUpload.SERVICE)).build()),
     new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);devices.postDelayed(this::stopScan,10000);}
 ScanCallback cb=new ScanCallback(){public void onScanResult(int t,ScanResult r){BluetoothDevice d=r.getDevice();String addr;try{addr=d.getAddress();}catch(SecurityException e){return;}if(found.containsKey(addr))return;found.put(addr,d);String n;try{n=d.getName();}catch(SecurityException e){n=null;}if(n==null||n.isEmpty())n="BLE reader";Button b=btn(n+" - "+addr);devices.addView(b);b.setOnClickListener(v->connect(d));}public void onScanFailed(int e){scanning=false;connection.setText("BLE scan failed: "+e);}};
 void stopScan(){if(scanner!=null&&scanning&&allowed())try{scanner.stopScan(cb);}catch(SecurityException ignored){}scanning=false;if(found.isEmpty())connection.setText("No BLE devices found. Power on reader and retry.");}
 void connect(BluetoothDevice d){if(!allowed())return;stopScan();try{connection.setText("Connecting...");sendBook.setEnabled(false);upload.stop("Connection changed.");if(gatt!=null)gatt.close();gatt=d.connectGatt(this,false,gattCb,BluetoothDevice.TRANSPORT_LE);}catch(SecurityException e){connection.setText("Bluetooth permission required");}}
 void sendSelectedBook() {
  if (gatt == null || upload.busy() || BookUpload.find(gatt) == null) return;
  File file = new File(getFilesDir(), "book.txt");
  if (!file.isFile() || file.length() == 0 || file.length() > BookUpload.MAX_BYTES) {
   uploadStatus.setText("Choose a nonempty plain-text file up to 128 KiB.");
   return;
  }
  try (FileInputStream in = new FileInputStream(file)) {
   byte[] bytes = new byte[(int) file.length()];
   new DataInputStream(in).readFully(bytes);
   sendBook.setEnabled(false);
   upload.start(gatt, bytes, 100 + pace.getProgress() * 25, focusColor, message -> {
    uploadStatus.setText(message);
    sendBook.setEnabled(gatt != null && BookUpload.find(gatt) != null && !upload.busy());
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
     gatt = null;
     upload.stop("Reader disconnected.");
     sendBook.setEnabled(false);
     connection.setText("Reader disconnected");
     g.close();
    }
   });
  }
  @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
   runOnUiThread(() -> {
    if (g != gatt) return;
    boolean ready = status == BluetoothGatt.GATT_SUCCESS && BookUpload.find(g) != null;
    connection.setText(ready ? "Reader connected" : "Upload service unavailable.");
    sendBook.setEnabled(ready);
   });
  }
  @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
   runOnUiThread(() -> upload.written(g, c, status));
  }
  @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
   runOnUiThread(() -> upload.read(g, c, value, status));
  }
  @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
   byte[] value = c.getValue();
   byte[] packet = value == null ? new byte[0] : value.clone();
   runOnUiThread(() -> upload.read(g, c, packet, status));
  }
 };
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] x){super.onRequestPermissionsResult(r,p,x);if(r==BLE){if(allowed())scan();else Toast.makeText(this,"Bluetooth permission required",1).show();}}
 @Override protected void onDestroy(){upload.stop("Closed");if(scanner!=null&&scanning&&allowed())try{scanner.stopScan(cb);}catch(SecurityException ignored){}if(gatt!=null){gatt.close();gatt=null;}super.onDestroy();}
}
