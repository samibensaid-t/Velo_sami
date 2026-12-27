# تدقيق الأمان والخصوصية — VELI SAMI

## 1. قراءة فقط صارمة (Strict Read-Only)
- يستخدم التطبيق `MediaStore.Video.Media.EXTERNAL_CONTENT_URI` عبر `ContentResolver.query(...)` فقط.
- لا توجد أي استدعاءات لـ `contentResolver.insert`, `contentResolver.update`, أو `contentResolver.delete`.
- لا توجد أي عمليات حذف، نقل، إعادة تسمية، أو كتابة (`FileOutputStream`, `FileWriter`, `delete()`, `renameTo()`) على وسائط المستخدم.
- التخزين المسموح فقط: `SharedPreferences` الخاص بالتطبيق (`watched_prefs` و `veli_sami_settings`) وذاكرة المصغّرات المؤقتة داخل الذاكرة (`LruCache`).
- لا يطلب التطبيق صلاحية `MANAGE_EXTERNAL_STORAGE`.

## 2. عمل محلي بالكامل (Offline-Only)
- لا يحتوي `AndroidManifest.xml` على صلاحية `android.permission.INTERNET`.
- لا يحتوي المشروع على أي مكتبات شبكية أو تحليلات أو إعلانات أو تتبّع.

## 3. الصلاحيات المطلوبة فقط
- `android.permission.READ_MEDIA_VIDEO` للأجهزة بنظام Android 13+ (API 33+).
- `android.permission.READ_EXTERNAL_STORAGE` مع `android:maxSdkVersion="32"` للأجهزة بنظام Android 11–12 (API 30–32).

## 4. إدارة الذاكرة والمشغّلات
- كل `ExoPlayer` يتم تحريره عبر `release()` داخل `onViewDetachedFromWindow` و `onViewRecycled` وعند `onDestroy()`.
- لا تسريب لـ `Context` أو `Player`.

## 5. سلامة عرض الفيديو
- `PlayerView` بأبعاد `match_parent` × `match_parent` دون أي `padding` أو `margin` أو `translation` أو `scale` يدوي.
- النمط الافتراضي `RESIZE_MODE_FIT` متمركز عبر `AspectRatioFrameLayout` الداخلي.
- نمط Cover يستخدم `RESIZE_MODE_ZOOM` المتمركز أيضًا دون هروب أو انزياح.
