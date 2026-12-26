package com.nokia.ultra;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import androidx.appcompat.widget.AppCompatButton;

/** Resolution-independent browser controls, including on firmware fonts without symbol glyphs. */
final class BrowserToolbarButton extends AppCompatButton {
  enum Icon { BACK, FORWARD, RELOAD, HOME, BOOKMARKS, FULLSCREEN, ADD, CLOSE, MENU }

  private final Icon icon;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path path = new Path();
  private boolean loading;

  void setLoading(boolean value) {
    if (loading == value) return;
    loading = value;
    String description = loading ? "停止加载" : "刷新";
    setContentDescription(description);
    setTooltipText(description);
    invalidate();
  }

  BrowserToolbarButton(Context context, Icon icon) {
    super(context);
    this.icon = icon;
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.7f);
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeJoin(Paint.Join.ROUND);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int save = canvas.save();
    float scale = Math.min(getWidth(), getHeight()) / 31f;
    canvas.translate(getWidth() / 2f, getHeight() / 2f);
    canvas.scale(scale, scale);
    canvas.translate(-10, -10);
    paint.setColor(getCurrentTextColor());
    path.reset();
    switch (loading ? Icon.CLOSE : icon) {
      case MENU:
        for (int i = 4; i <= 16; i += 6) canvas.drawCircle(i, 10, .8f, paint);
        break;
      case ADD:
        canvas.drawLine(10, 3, 10, 17, paint);
        canvas.drawLine(3, 10, 17, 10, paint);
        break;
      case CLOSE:
        canvas.drawLine(5, 5, 15, 15, paint);
        canvas.drawLine(5, 15, 15, 5, paint);
        break;
      case BACK:
      case FORWARD:
        if (icon == Icon.FORWARD) {
          canvas.translate(20, 0);
          canvas.scale(-1, 1);
        }
        path.moveTo(11, 4); path.lineTo(5, 10); path.lineTo(11, 16);
        canvas.drawPath(path, paint);
        canvas.drawLine(5, 10, 17, 10, paint);
        break;
      case RELOAD:
        canvas.drawArc(3, 3, 17, 17, 35, 285, false, paint);
        path.moveTo(17, 3); path.lineTo(17, 8); path.lineTo(12, 8);
        canvas.drawPath(path, paint);
        break;
      case HOME:
        path.moveTo(2, 9); path.lineTo(10, 2); path.lineTo(18, 9);
        path.moveTo(5, 8); path.lineTo(5, 18); path.lineTo(8, 18);
        path.lineTo(8, 12); path.lineTo(12, 12); path.lineTo(12, 18);
        path.lineTo(15, 18); path.lineTo(15, 8);
        canvas.drawPath(path, paint);
        break;
      case BOOKMARKS:
        for (int i = 0; i < 10; i++) {
          double angle = -Math.PI / 2 + i * Math.PI / 5;
          float radius = (i & 1) == 0 ? 8f : 3.6f;
          float x = 10 + radius * (float) Math.cos(angle);
          float y = 10 + radius * (float) Math.sin(angle);
          if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        canvas.drawPath(path, paint);
        break;
      case FULLSCREEN:
        path.moveTo(3, 8); path.lineTo(3, 3); path.lineTo(8, 3);
        path.moveTo(12, 3); path.lineTo(17, 3); path.lineTo(17, 8);
        path.moveTo(17, 12); path.lineTo(17, 17); path.lineTo(12, 17);
        path.moveTo(8, 17); path.lineTo(3, 17); path.lineTo(3, 12);
        canvas.drawPath(path, paint);
        break;
    }
    canvas.restoreToCount(save);
  }
}
