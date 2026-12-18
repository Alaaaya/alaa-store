package com.alaa.testapp;
import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.TextView;
public class MainActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setText("Alaa Test App v" + BuildInfo.VERSION);
        t.setTextSize(48); t.setTextColor(Color.WHITE);
        t.setBackgroundColor(Color.BLACK);
        setContentView(t);
    }
}
