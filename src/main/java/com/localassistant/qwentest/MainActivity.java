package com.localassistant.qwentest;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
private static final int PICK_MODEL = 101;
private static final int GGUF_MAGIC = 0x47475546;
private static final String MODEL_URI = "model_uri";
private static final String COPIED_URI = "copied_model_uri";
private static final Object MODEL_LOCK = new Object();

private TextView status;
private Button choose;
private Button test;
private boolean running;

private static native byte[] runQwen(byte[] path, int threads) throws IOException;

@Override
protected void onCreate(Bundle state) {
super.onCreate(state);

LinearLayout screen = new LinearLayout(this);
screen.setOrientation(LinearLayout.VERTICAL);
int padding = Math.round(24 * getResources().getDisplayMetrics().density);
screen.setPadding(padding, padding, padding, padding);

TextView title = new TextView(this);
title.setText("Qwen — офлайн-тест");
title.setTextSize(26);
screen.addView(title);

status = new TextView(this);
status.setTextSize(16);
screen.addView(status);

choose = new Button(this);
choose.setText("Выбрать модель");
choose.setOnClickListener(view -> {
Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
intent.addCategory(Intent.CATEGORY_OPENABLE);
intent.setType("*/*");
intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
| Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
startActivityForResult(intent, PICK_MODEL);
});
screen.addView(choose);

test = new Button(this);
test.setText("Проверить Qwen");
test.setOnClickListener(view -> startTest());
screen.addView(test);

setContentView(screen);
boolean selected = preferences().contains(MODEL_URI);
test.setEnabled(selected);
status.setText(selected ? "Модель выбрана. Нажми «Проверить Qwen»."
: "Выбери скачанный файл GGUF из папки «Загрузки».");
}

private SharedPreferences preferences() {
return getPreferences(MODE_PRIVATE);
}

@Override
protected void onActivityResult(int requestCode, int resultCode, Intent data) {
super.onActivityResult(requestCode, resultCode, data);
if (requestCode != PICK_MODEL || resultCode != RESULT_OK
|| data == null || data.getData() == null) {
return;
}

Uri uri = data.getData();
try {
getContentResolver().takePersistableUriPermission(
uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
preferences().edit()
.putString(MODEL_URI, uri.toString())
.remove(COPIED_URI)
.apply();
test.setEnabled(true);
status.setText("Модель выбрана. Нажми «Проверить Qwen».");
} catch (SecurityException e) {
status.setText("Android не дал сохранить доступ. Выбери файл из «Загрузок».");
}
}

private void startTest() {
String saved = preferences().getString(MODEL_URI, null);
if (running || saved == null) {
return;
}

running = true;
choose.setEnabled(false);
test.setEnabled(false);
status.setText("Готовлю модель. При первом запуске копирую GGUF в папку приложения.");

new Thread(() -> {
String message;
try {
synchronized (MODEL_LOCK) {
System.loadLibrary("qwen_offline");
File local = prepareModel(Uri.parse(saved));

runOnUiThread(() -> {
if (!isDestroyed()) {
status.setText("Qwen загружает модель и считает 2 + 2.");
}
});

int threads = Math.max(1, Math.min(4,
Runtime.getRuntime().availableProcessors()));
byte[] answer = runQwen(
local.getAbsolutePath().getBytes(StandardCharsets.UTF_8), threads);
String text = new String(answer, StandardCharsets.UTF_8).trim();
message = text.isEmpty() ? "Модель вернула пустой ответ."
: "Вопрос: сколько будет 2 + 2?\nОтвет Qwen: " + text;
}
} catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
String detail = e.getMessage();
message = "Не удалось запустить Qwen: "
+ (detail == null ? e.getClass().getSimpleName() : detail);
}

String result = message;
runOnUiThread(() -> {
if (!isDestroyed()) {
running = false;
status.setText(result);
choose.setEnabled(true);
test.setEnabled(true);
}
});
}, "qwen-offline").start();
}

private File prepareModel(Uri uri) throws IOException {
File model = new File(getFilesDir(), "qwen-model.gguf");
String identifier = uri.toString();

if (model.isFile() && model.length() > 8
&& identifier.equals(preferences().getString(COPIED_URI, null))) {
return model;
}

preferences().edit().remove(COPIED_URI).commit();
if (model.exists() && !model.delete()) {
throw new IOException("Не удалось заменить предыдущую копию модели.");
}

File partial = new File(getFilesDir(), "qwen-model.part");
try {
InputStream raw = getContentResolver().openInputStream(uri);
if (raw == null) {
throw new IOException("Android не открыл файл GGUF.");
}

try (DataInputStream input = new DataInputStream(raw)) {
int magic = input.readInt();
int version = Integer.reverseBytes(input.readInt());
if (magic != GGUF_MAGIC || (version != 2 && version != 3)) {
throw new IOException("Выбранный файл не похож на GGUF версии 2 или 3.");
}

try (FileOutputStream output = new FileOutputStream(partial)) {
output.write(new byte[]{'G', 'G', 'U', 'F'});
output.write(version);
output.write(0);
output.write(0);
output.write(0);

byte[] buffer = new byte[1024 * 1024];
int count;
while ((count = input.read(buffer)) != -1) {
output.write(buffer, 0, count);
}
}
}

if (!partial.renameTo(model)) {
throw new IOException("Не удалось сохранить локальную копию модели.");
}

preferences().edit().putString(COPIED_URI, identifier).apply();
return model;
} finally {
if (partial.exists()) {
partial.delete();
}
}
}
}
