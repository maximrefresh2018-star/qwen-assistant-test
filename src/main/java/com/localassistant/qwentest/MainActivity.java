package com.localassistant.qwentest;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

public class MainActivity extends Activity {
private static final int PICK_MODEL = 101;
private static final String MODEL_URI = "model_uri";
private static final int GGUF_MAGIC = 0x47475546;

private TextView status;
private Button choose;

@Override
protected void onCreate(Bundle savedInstanceState) {
super.onCreate(savedInstanceState);

LinearLayout screen = new LinearLayout(this);
screen.setOrientation(LinearLayout.VERTICAL);
int padding = Math.round(24 * getResources().getDisplayMetrics().density);
screen.setPadding(padding, padding, padding, padding);

TextView title = new TextView(this);
title.setText("Локальный помощник");
title.setTextSize(26);
screen.addView(title);

status = new TextView(this);
status.setTextSize(16);
status.setText("Выбери скачанную модель GGUF из папки «Загрузки».");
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

setContentView(screen);

String saved = getPreferences(MODE_PRIVATE).getString(MODEL_URI, null);
if (saved != null) {
checkModel(Uri.parse(saved), false);
}
}

@Override
protected void onActivityResult(int requestCode, int resultCode, Intent data) {
super.onActivityResult(requestCode, resultCode, data);
if (requestCode == PICK_MODEL && resultCode == RESULT_OK
&& data != null && data.getData() != null) {
checkModel(data.getData(), true);
}
}

private void checkModel(Uri uri, boolean save) {
choose.setEnabled(false);
status.setText("Читаю заголовок файла…");

new Thread(() -> {
String message;
try {
int version = readGgufVersion(uri);
String name = displayName(uri);
if (save) {
getContentResolver().takePersistableUriPermission(
uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
getPreferences(MODE_PRIVATE).edit()
.putString(MODEL_URI, uri.toString()).apply();
}
message = "Файл доступен: " + name
+ "\nВерсия формата GGUF: " + version
+ "\nЗаголовок прочитан. Запуск модели пока не подключён.";
} catch (Exception error) {
message = "Не удалось проверить файл: " + error.getMessage()
+ "\nВыбери скачанный GGUF из папки «Загрузки».";
}

String result = message;
runOnUiThread(() -> {
status.setText(result);
choose.setEnabled(true);
});
}, "gguf-check").start();
}

private int readGgufVersion(Uri uri) throws IOException {
InputStream stream = getContentResolver().openInputStream(uri);
if (stream == null) {
throw new IOException("Android не открыл файл");
}

try (DataInputStream input = new DataInputStream(stream)) {
if (input.readInt() != GGUF_MAGIC) {
throw new IOException("в начале файла нет сигнатуры GGUF");
}
int version = Integer.reverseBytes(input.readInt());
if (version != 2 && version != 3) {
throw new IOException("неожиданная версия GGUF: " + version);
}
return version;
}
}

private String displayName(Uri uri) {
try (Cursor cursor = getContentResolver().query(
uri, new String[]{OpenableColumns.DISPLAY_NAME},
null, null, null)) {
if (cursor != null && cursor.moveToFirst()) {
String name = cursor.getString(0);
if (name != null) {
return name;
}
}
}
return "выбранный файл GGUF";
}
}
