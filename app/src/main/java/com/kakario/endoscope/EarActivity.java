package com.kakario.endoscope;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.wifiview.nativelibs.NativeLibs;
import com.wifiview.nativelibs.StreamSelf;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 와이파이 카메라 귀이개 화면 */
public class EarActivity extends AppCompatActivity {

    private static final float[] ZOOM_STEPS = {1f, 1.5f, 2f, 3f};

    private ImageView preview;
    private FrameLayout stage;
    private TextView status, btnZoom;

    private NativeLibs cam;
    private Thread worker;
    private volatile boolean running = false;
    private volatile byte[] lastJpeg;
    private volatile Bitmap lastBitmap;
    private long lastFrameAt = 0;

    private int rotation = 0;
    private boolean mirror = false;
    private float zoom = 1f, panX = 0f, panY = 0f;

    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_ear);
        stage = findViewById(R.id.stage);
        preview = findViewById(R.id.preview);
        status = findViewById(R.id.status);
        btnZoom = findViewById(R.id.btnZoom);
        findViewById(R.id.btnLamp).setVisibility(View.INVISIBLE);

        findViewById(R.id.btnShot).setOnClickListener(v -> takePhoto());
        findViewById(R.id.btnGallery).setOnClickListener(v ->
                startActivity(new Intent(this, GalleryActivity.class)));
        findViewById(R.id.btnRotate).setOnClickListener(v -> {
            rotation = (rotation + 90) % 360;
            panX = panY = 0;
            applyTransform();
        });
        findViewById(R.id.btnMirror).setOnClickListener(v -> {
            mirror = !mirror;
            applyTransform();
        });
        btnZoom.setOnClickListener(v -> {
            int next = 0;
            for (int i = 0; i < ZOOM_STEPS.length; i++) {
                if (zoom < ZOOM_STEPS[i] - 0.01f) { next = i; break; }
            }
            setZoom(ZOOM_STEPS[next]);
        });
        setupGestures();

        int r = NativeLibs.load(this);
        if (r == 1) {
            status.setText("귀이개 화면을 보려면\niTiMO 앱이 폰에 설치돼 있어야 해요\n(설치만 돼 있으면 되고, 켤 필요는 없어요)");
        } else if (r == 2) {
            status.setText("iTiMO 앱에서 영상 모듈을 불러오지 못했어요\niTiMO 앱을 최신으로 업데이트해 주세요");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (NativeLibs.load(this) == 0) startStream();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopStream();
    }

    // ---------- 와이파이 고정 ----------
    /** 귀이개 와이파이는 인터넷이 없어서, 앱 통신을 와이파이로 고정해야 영상이 들어옴 */
    private boolean bindWifi() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return false;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                cm.bindProcessToNetwork(n);
                return true;
            }
        }
        return false;
    }

    private void unbindWifi() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm != null) cm.bindProcessToNetwork(null);
    }

    // ---------- 영상 받기 ----------
    private void startStream() {
        if (running) return;
        running = true;
        status.setText("귀이개 연결 중...");
        status.setVisibility(View.VISIBLE);
        worker = new Thread(this::streamLoop, "ear-stream");
        worker.start();
    }

    private void stopStream() {
        running = false;
        if (worker != null) {
            try {
                worker.join(1500);
            } catch (InterruptedException ignored) {
            }
            worker = null;
        }
        unbindWifi();
    }

    private void streamLoop() {
        while (running) {
            if (!bindWifi()) {
                showStatus("폰을 귀이개 와이파이에 연결해 주세요");
                sleep(1500);
                continue;
            }
            cam = new NativeLibs();
            boolean ok = false;
            try {
                ok = cam.startPreview();
            } catch (Throwable ignored) {
            }
            if (!ok) {
                showStatus("귀이개를 찾는 중...\n귀이개 전원과 와이파이 연결을 확인해 주세요");
                safeRelease();
                sleep(1500);
                continue;
            }
            StreamSelf.VideoParams params = new StreamSelf.VideoParams();
            Bitmap yuvBmp = null;
            lastFrameAt = System.currentTimeMillis();
            while (running) {
                byte[] frame = cam.getOneFrameBuffer();
                Bitmap bmp = null;
                if (frame != null && frame.length > 0) {
                    bmp = BitmapFactory.decodeByteArray(frame, 0, frame.length);
                    if (bmp != null) lastJpeg = frame;
                }
                if (bmp == null) {
                    // 일부 기종은 JPEG 대신 YUYV로 보냄
                    cam.getVideoFormat(params);
                    if (params.video_width > 0 && params.video_height > 0) {
                        if (yuvBmp == null || yuvBmp.getWidth() != params.video_width
                                || yuvBmp.getHeight() != params.video_height) {
                            yuvBmp = Bitmap.createBitmap(params.video_width, params.video_height,
                                    Bitmap.Config.ARGB_8888);
                        }
                        if (cam.drawYUV2ARGB(yuvBmp) > 0) {
                            bmp = yuvBmp.copy(Bitmap.Config.ARGB_8888, false);
                            lastJpeg = null;
                        }
                    }
                }
                if (bmp != null) {
                    lastFrameAt = System.currentTimeMillis();
                    showFrame(bmp);
                } else {
                    if (System.currentTimeMillis() - lastFrameAt > 5000) {
                        showStatus("영상이 끊겼어요. 다시 연결하는 중...");
                        break;
                    }
                    sleep(8);
                }
            }
            safeRelease();
        }
    }

    private void safeRelease() {
        if (cam == null) return;
        try {
            cam.stopPreview();
        } catch (Throwable ignored) {
        }
        try {
            cam.destroyCamera();
        } catch (Throwable ignored) {
        }
        cam = null;
    }

    private void showFrame(Bitmap bmp) {
        ui.post(() -> {
            if (status.getVisibility() == View.VISIBLE) status.setVisibility(View.GONE);
            Bitmap old = lastBitmap;
            lastBitmap = bmp;
            preview.setImageBitmap(bmp);
            if (old != null && old != bmp && !old.isRecycled()) old.recycle();
        });
    }

    private void showStatus(String s) {
        ui.post(() -> {
            status.setText(s);
            status.setVisibility(View.VISIBLE);
        });
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    // ---------- 확대·회전·반전 ----------
    private void applyTransform() {
        int W = stage.getWidth(), H = stage.getHeight();
        preview.setRotation(rotation);
        boolean sideways = rotation % 180 != 0;
        // 옆으로 돌렸을 때 화면 밖으로 넘치지 않게 맞춤
        float fit = 1f;
        if (sideways && W > 0 && H > 0) fit = Math.min((float) W / H, (float) H / W);
        float s = fit * zoom;
        preview.setScaleX(s * (mirror ? -1 : 1));
        preview.setScaleY(s);
        float maxX = Math.max(0, (W * s - W) / 2f);
        float maxY = Math.max(0, (H * s - H) / 2f);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
        preview.setTranslationX(panX);
        preview.setTranslationY(panY);
        btnZoom.setText(String.format(Locale.US, "%.1fx", zoom));
    }

    private void setZoom(float z) {
        zoom = Math.max(1f, Math.min(4f, z));
        if (zoom <= 1.001f) panX = panY = 0;
        applyTransform();
    }

    private void setupGestures() {
        ScaleGestureDetector sd = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(@NonNull ScaleGestureDetector d) {
                        setZoom(zoom * d.getScaleFactor());
                        return true;
                    }
                });
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onScroll(@Nullable MotionEvent e1, @NonNull MotionEvent e2, float dx, float dy) {
                if (zoom > 1.001f) {
                    panX -= dx;
                    panY -= dy;
                    applyTransform();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                setZoom(zoom > 1.001f ? 1f : 2f);
                return true;
            }
        });
        stage.setOnTouchListener((v, ev) -> {
            sd.onTouchEvent(ev);
            if (!sd.isInProgress()) gd.onTouchEvent(ev);
            return true;
        });
    }

    // ---------- 사진 ----------
    private void takePhoto() {
        byte[] jpeg = lastJpeg;
        Bitmap bmp = lastBitmap;
        if (jpeg == null && (bmp == null || bmp.isRecycled())) {
            toast("귀이개 화면이 아직 안 나왔어요");
            return;
        }
        final Bitmap copy = jpeg == null ? bmp.copy(Bitmap.Config.ARGB_8888, false) : null;
        new Thread(() -> {
            boolean ok = save(jpeg, copy);
            ui.post(() -> {
                View root = findViewById(android.R.id.content);
                root.setAlpha(0.3f);
                root.animate().alpha(1f).setDuration(200).start();
                toast(ok ? "사진 저장됨" : "사진 저장 실패");
            });
        }).start();
    }

    private boolean save(byte[] jpeg, Bitmap bmp) {
        String name = "EAR_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(new Date()) + ".jpg";
        ContentResolver cr = getContentResolver();
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + MainActivity.FOLDER);
        Uri uri = null;
        try {
            uri = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
            if (uri == null) return false;
            try (OutputStream out = cr.openOutputStream(uri)) {
                if (jpeg != null) out.write(jpeg);
                else bmp.compress(Bitmap.CompressFormat.JPEG, 95, out);
            }
            return true;
        } catch (Exception e) {
            if (uri != null) cr.delete(uri, null, null);
            return false;
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopStream();
    }
}
