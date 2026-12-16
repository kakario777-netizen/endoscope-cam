package com.kakario.endoscope;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/** 첫 화면: 내시경(USB) / 귀이개(와이파이) 고르기 */
public class HomeActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.BLACK);
        int p = dp(24);
        root.setPadding(p, p, p, p);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        root.addView(logo, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView title = new TextView(this);
        title.setText("내시경 카메라");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(12), 0, dp(32));
        root.addView(title);

        root.addView(card("내시경", "C타입 단자에 꽂는 USB 내시경",
                () -> startActivity(new Intent(this, MainActivity.class))));
        root.addView(card("귀이개", "와이파이로 연결하는 카메라 귀이개",
                () -> startActivity(new Intent(this, EarActivity.class))));
        root.addView(card("보관함", "찍은 사진·영상 보기",
                () -> startActivity(new Intent(this, GalleryActivity.class))));
        setContentView(root);
    }

    private LinearLayout card(String name, String desc, Runnable onClick) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        c.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1C1C1E);
        bg.setCornerRadius(dp(16));
        c.setBackground(bg);
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        c.addView(t);
        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextColor(0x99FFFFFF);
        d.setTextSize(14);
        d.setPadding(0, dp(4), 0, 0);
        c.addView(d);
        c.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
