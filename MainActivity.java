package app.roaddeck;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity implements LocationListener {
    static final int BG = 0xFF07131F, PANEL = 0xFF10263A, AMBER = 0xFFFFB238, TEXT = 0xFFEAF4FF, MUTED = 0xFF8FA9C2;
    TextView speed, trip, hello;
    ImageView car;
    SharedPreferences prefs;
    LocationManager gps;
    Location last;
    float meters, top;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("deck", 0);
        gps = (LocationManager) getSystemService(LOCATION_SERVICE);

        LinearLayout root = box(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(12), dp(20), dp(12));

        LinearLayout head = box(LinearLayout.HORIZONTAL);
        hello = text("", 22, TEXT);
        hello.setOnClickListener(v -> askName());
        head.addView(hello, new LinearLayout.LayoutParams(0, -2, 1));
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("EEE d MMM   h:mm a");
        clock.setFormat24Hour("EEE d MMM   HH:mm");
        clock.setTextSize(22);
        clock.setTextColor(TEXT);
        head.addView(clock);
        root.addView(head);

        LinearLayout mid = box(LinearLayout.HORIZONTAL);
        LinearLayout gauge = box(LinearLayout.VERTICAL);
        gauge.setGravity(Gravity.CENTER);
        speed = text("0", 96, AMBER);
        speed.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        trip = text("Waiting for GPS", 16, MUTED);
        trip.setOnClickListener(v -> { meters = 0; top = 0; trip.setText("Trip reset"); });
        gauge.addView(speed);
        gauge.addView(text("km/h", 18, MUTED));
        gauge.addView(trip);
        mid.addView(gauge, new LinearLayout.LayoutParams(0, -1, 1));

        car = new ImageView(this);
        car.setScaleType(ImageView.ScaleType.CENTER_CROP);
        car.setBackground(card());
        car.setClipToOutline(true);
        car.setContentDescription("Your car photo. Tap to choose.");
        car.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, 1); } catch (Exception e) { toast("No file picker on this unit"); }
        });
        mid.addView(car, new LinearLayout.LayoutParams(0, -1, 1.4f));
        root.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout dock = box(LinearLayout.HORIZONTAL);
        tile(dock, "Maps", v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))));
        tile(dock, "Music", v -> open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)));
        tile(dock, "Phone", v -> open(new Intent(Intent.ACTION_DIAL)));
        tile(dock, "All apps", v -> allApps());
        tile(dock, "Settings", v -> open(new Intent(Settings.ACTION_SETTINGS)));
        root.addView(dock, new LinearLayout.LayoutParams(-1, dp(76)));
        setContentView(root);

        greet();
        String photo = prefs.getString("photo", null);
        if (photo != null) showPhoto(Uri.parse(photo));
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 2);
    }

    void greet() { hello.setText("Welcome, " + prefs.getString("name", "driver (tap to set name)")); }

    void askName() {
        EditText input = new EditText(this);
        new AlertDialog.Builder(this).setTitle("Your name").setView(input)
            .setPositiveButton("Save", (d, w) -> { prefs.edit().putString("name", input.getText().toString()).apply(); greet(); })
            .show();
    }

    void showPhoto(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(getContentResolver().openInputStream(uri), null, o);
            o.inSampleSize = Math.max(1, o.outWidth / 1280);
            o.inJustDecodeBounds = false;
            car.setImageBitmap(BitmapFactory.decodeStream(getContentResolver().openInputStream(uri), null, o));
        } catch (Exception e) { toast("Couldn't open that photo"); }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != 1 || result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        prefs.edit().putString("photo", uri.toString()).apply();
        showPhoto(uri);
    }

    void allApps() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).loadLabel(pm).toString();
        new AlertDialog.Builder(this).setTitle("All apps").setItems(names, (d, i) ->
            open(pm.getLaunchIntentForPackage(apps.get(i).activityInfo.packageName))).show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && gps.getAllProviders().contains(LocationManager.GPS_PROVIDER))
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
    }
    @Override protected void onPause() { super.onPause(); gps.removeUpdates(this); last = null; }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { onResume(); }

    @Override public void onLocationChanged(Location l) {
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        if (kmh < 3) kmh = 0;
        if (last != null && kmh > 0 && l.getAccuracy() < 30) meters += last.distanceTo(l);
        last = l;
        top = Math.max(top, kmh);
        speed.setText(String.valueOf(Math.round(kmh)));
        trip.setText(String.format(Locale.US, "Trip %.1f km, top %.0f km/h", meters / 1000, top));
    }
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) { trip.setText("Turn on GPS"); }
    @Override public void onBackPressed() {}

    void open(Intent i) { try { startActivity(i); } catch (Exception e) { toast("No app found for this"); } }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    LinearLayout box(int dir) { LinearLayout l = new LinearLayout(this); l.setOrientation(dir); return l; }
    TextView text(String s, int size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.CENTER_VERTICAL); return t; }
    GradientDrawable card() { GradientDrawable g = new GradientDrawable(); g.setColor(PANEL); g.setCornerRadius(dp(18)); return g; }
    void tile(LinearLayout dock, String label, View.OnClickListener click) {
        TextView t = text(label, 20, TEXT);
        t.setGravity(Gravity.CENTER);
        t.setBackground(card());
        t.setFocusable(true);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.setMargins(dp(4), dp(8), dp(4), 0);
        dock.addView(t, p);
    }
}
