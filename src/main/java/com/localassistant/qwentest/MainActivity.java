package com.localassistant.qwentest;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
private static final int MAX_QUESTION_BYTES = 4096;
private static final String MODEL_URI = "model_uri";
private static final String COPIED_URI = "copied_model_uri";
private static final Object MODEL_LOCK = new Object();

private TextView status;
private TextView answer;
private EditText question;
private Button choose;
private Button send;
private boolean running;

private static native byte[] runQwenQuestion(
byte[] modelPath, byte[] question, int threads) throws IOException;

@Override
protected void onCreate(Bundle state) {
super.onCreate(state);

ScrollView scroll = new ScrollView(this);
LinearLayout screen = new LinearLayout(this);
screen.setOrientation(LinearLayout.VERTICAL);
int padding = Math.round(20 * getResources().getDisplayMetrics().density);
screen.setPadding(padding, padding, padding, padding);
scroll.addView(screen);

TextView title = new TextView(this);
title.setText("Qwen — офлайн-помощник");
title.setTextSize(24);
screen.addView(title);

choose = new Button(this);
choose.setText("Выбрать модель");
choose.setOnClickListener(view -> pickModel());
screen.addView(choose);

status = new TextView(this);
status.setTextSize(16);
screen.addView(status);

question = new EditText(this);
question.setId(1001);
question.setHint("Напиши свой вопрос");
question.setInputType(InputType.TYPE_CLASS_TEXT
| InputType.TYPE_TEXT_FLAG_MULTI_LINE
| InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
question.setMinLines(2);
question.setMaxLines(6);
screen.addView(question);

send = new Button(this);
send.setText("Отправить");
send.setOnClickListener(view -> sendQuestion());
screen.addView(send);

answer = new TextView(this);
answer.setTextSize(18);
answer.setTextIsSelectable(true);
screen.addView(answer);

setContentView(scroll);
boolean selected = preferences().contains(MODEL_URI);
send.setEnabled(selected);
status.setText(selected
? "Модель выбрана. Введи свой вопрос."
: "Сначала выбери файл модели GGUF.");
}

private SharedPreferences preferences() {
return getPreferences(MODE_PRIVATE);
}

private void pickModel() {
Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
intent.addCategory(Intent.CATEGORY_OPENABLE);
intent.setType("*/*");
intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
| Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
startActivityForResult(intent, PICK_MODEL);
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
send.setEnabled(true);
status.setText("Модель выбрана. Введи свой вопрос.");
} catch (SecurityException e) {
status.setText("Не удалось сохранить доступ. Выбери GGUF из «Загрузок».");
}
}

private void sendQuestion() {
String saved = preferences().getString(MODEL_URI, null);
if (running || saved == null) {
return;
}

String text = question.getText().toString().trim();
if (text.isEmpty()) {
question.setError("Введи вопрос");
return;
}

byte[] questionBytes = text.getBytes(StandardCharsets.UTF_8);
if (questionBytes.length > MAX_QUESTION_BYTES) {
question.setError("Вопрос слишком длинный. Сократи его.");
return;
}

running = true;
choose.setEnabled(false);
send.setEnabled(false);
question.setEnabled(false);
answer.setText("");
status.setText("Подготавливаю модель…");

new Thread(() -> {
String resultText;
String resultStatus;
try {
synchronized (MODEL_LOCK) {
System.loadLibrary("qwen_offline");
File model = prepareModel(Uri.parse(saved));

runOnUiThread(() -> {
if (!isDestroyed()) {
status.setText("Qwen готовит ответ…");
}
});

int threads = Math.max(1, Math.min(4,
Runtime.getRuntime().availableProcessors()));
byte[] response = runQwenQuestion(
model.getAbsolutePath().getBytes(StandardCharsets.UTF_8),
questionBytes,
threads);
String decoded = new String(response, StandardCharsets.UTF_8).trim();
resultText = decoded.isEmpty() ? "Модель вернула пустой ответ." : decoded;
resultStatus = decoded.isEmpty() ? "Нет ответа" : "Ответ Qwen";
}
} catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
String detail = e.getMessage();
resultText = detail == null ? e.getClass().getSimpleName() : detail;
resultStatus = "Не удалось получить ответ";
}

final String displayedText = resultText;
final String displayedStatus = resultStatus;
runOnUiThread(() -> {
if (!isDestroyed()) {
running = false;
status.setText(displayedStatus);
answer.setText(displayedText);
question.setEnabled(true);
choose.setEnabled(true);
send.setEnabled(true);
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
throw new IOException("Не удалось удалить предыдущую копию модели.");
}

File partial = new File(getFilesDir(), "qwen-model.part");
try {
InputStream raw = getContentResolver().openInputStream(uri);
if (raw == null) {
throw new IOException("Android не смог открыть файл модели.");
}

try (DataInputStream input = new DataInputStream(raw)) {
int magic = input.readInt();
int rawVersion = input.readInt();
int version = Integer.reverseBytes(rawVersion);
if (magic != GGUF_MAGIC || (version != 2 && version != 3)) {
throw new IOException("Выбери файл GGUF версии 2 или 3.");
}

try (FileOutputStream output = new FileOutputStream(partial)) {
output.write(new byte[] {
'G', 'G', 'U', 'F', (byte) version, 0, 0, 0
});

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
