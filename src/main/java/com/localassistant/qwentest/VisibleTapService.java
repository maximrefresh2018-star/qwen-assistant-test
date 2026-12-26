package com.localassistant.qwentest;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayDeque;

public final class VisibleTapService extends AccessibilityService {
static VisibleTapService active;
interface Guard { boolean allowed(); }
interface Done { void complete(boolean ok); }

private final Handler handler = new Handler(Looper.getMainLooper());
private View marker;
private WindowManager manager;

@Override protected void onServiceConnected() { active = this; }
@Override public void onAccessibilityEvent(AccessibilityEvent event) { }
@Override public void onInterrupt() { clear(); }

@Override public void onDestroy() {
if (active == this) active = null;
clear();
super.onDestroy();
}

private void clear() {
if (marker != null) {
try {
manager.removeViewImmediate(marker);
} catch (RuntimeException ignored) { }
marker = null;
}
}

private Rect find(String key, Rect button) {
boolean appActive = false;
Rect imeKey = null;

for (AccessibilityWindowInfo w : getWindows()) {
if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
&& w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;

AccessibilityNodeInfo root = w.getRoot();
if (root == null) continue;

if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
&& w.isFocused()
&& getPackageName().contentEquals(root.getPackageName())) {
appActive = true;
}

if (key == null || w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;

Rect bounds = new Rect();
w.getBoundsInScreen(bounds);
ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
queue.add(root);

for (int n = 0; !queue.isEmpty() && n < 600; n++) {
AccessibilityNodeInfo node = queue.remove();
if (!node.isVisibleToUser()) continue;

if (node.isClickable() && node.isEnabled()
&& (matches(key, node.getText())
|| matches(key, node.getContentDescription()))) {
Rect b = new Rect();
node.getBoundsInScreen(b);
if (!b.isEmpty() && bounds.contains(b)) {
if (imeKey != null && !imeKey.equals(b)) return null;
imeKey = b;
}
}

for (int i = 0; i < node.getChildCount(); i++) {
AccessibilityNodeInfo child = node.getChild(i);
if (child != null) queue.add(child);
}
}
}

return !appActive ? null : key == null ? button : imeKey;
}

private boolean matches(String key, CharSequence label) {
if (label == null) return false;
String s = label.toString().trim();
return s.equalsIgnoreCase(key)
|| key.equals(" ") && (s.equalsIgnoreCase("space") || s.equalsIgnoreCase("пробел"));
}

boolean tap(String key, Rect button, Guard guard, Done done) {
if (!guard.allowed() || marker != null) return false;
Rect r = find(key, button);
if (r == null || r.isEmpty()) return false;

int x = r.centerX();
int y = r.centerY();
manager = getSystemService(WindowManager.class);
int size = Math.round(24 * getResources().getDisplayMetrics().density);

WindowManager.LayoutParams p = new WindowManager.LayoutParams(
size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
| WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
| WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
PixelFormat.TRANSLUCENT);
p.gravity = Gravity.TOP | Gravity.LEFT;
p.x = x - size / 2;
p.y = y - size / 2;

GradientDrawable dot = new GradientDrawable();
dot.setShape(GradientDrawable.OVAL);
dot.setColor(0x88ff8400);
dot.setStroke(3, 0xffff8400);

marker = new View(this);
marker.setBackground(dot);
try {
manager.addView(marker, p);
} catch (RuntimeException e) {
clear();
return false;
}

View current = marker;
handler.postDelayed(() -> {
Rect now = find(key, button);
if (active != this || marker != current || !guard.allowed() || !r.equals(now)) {
clear();
done.complete(false);
return;
}

Path path = new Path();
path.moveTo(x, y);
GestureDescription gesture = new GestureDescription.Builder()
.addStroke(new GestureDescription.StrokeDescription(path, 0, 55))
.build();

try {
if (dispatchGesture(gesture, new GestureResultCallback() {
@Override public void onCompleted(GestureDescription g) {
clear();
done.complete(true);
}

@Override public void onCancelled(GestureDescription g) {
clear();
done.complete(false);
}
}, handler)) return;
} catch (RuntimeException ignored) { }

clear();
done.complete(false);
}, 145);
return true;
}
}
