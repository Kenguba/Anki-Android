# diff_性能优化 — Anki-Android

本仓性能差异落点:学习界面设置页经典/现代双预览 INVISIBLE 叠放占位、预览 WebView 固定尺寸容器隔离只重绘、连体分段单选 onDraw 圆角矩形零 requestLayout、粗体宽度占位。
