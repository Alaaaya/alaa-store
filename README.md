# Alaa Store — متجر علاء

متجر APK لتلفزيونات Android TV لتطبيقات علاء بس. Native Java، بلا WebView وبلا أي مكتبات خارجية، خفيف على الأجهزة الضعيفة. واجهة عربي/إنجليزي (LTR دائماً)، خط Tajawal مدمج، تنقّل كامل بالريموت.

- الحزمة: `com.alaa.store` — minSdk 21 (تلفزيونات قديمة) / targetSdk 34
- الكتالوج: https://alaa-mirsa.duckdns.org/alaa-store/catalog.json
- رابط المتجر: https://alaa-mirsa.duckdns.org/alaa-store/AlaaStore-1.1.0.apk

## كيف تضيف تطبيق أو تحديث؟ (تعديل ملف واحد بس)

عدّل `catalog.json` على السيرفر (`/home/ubuntu/alaa-store/catalog.json`) وأضف عنصراً لقائمة `apps`:

```json
{
  "id": "myapp",
  "nameAr": "تطبيقي",
  "nameEn": "My App",
  "packageName": "com.example.myapp",
  "versionName": "1.2",
  "versionCode": 12,
  "sizeBytes": 12345678,
  "descriptionAr": "وصف بالعربي",
  "descriptionEn": "English description",
  "iconUrl": "https://…/icons/myapp.png",
  "apkUrl": "https://…/MyApp.apk",
  "sha256": "بصمة SHA256 لملف الـAPK (64 حرف hex)",
  "self": false
}
```

- `versionCode` لازم يكون أكبر من المثبّت عند المستخدم حتى يطلع زر «تحديث».
- `sha256` إجباري: المتجر بيرفض أي ملف ما بتطابق بصمته وما بيثبّته.
- تحديث المتجر نفسه: ارفع APK جديد، وعدّل عنصر `alaa-store` (`self: true`) بنفس الطريقة — versionCode أعلى + رابط + SHA256 جديد. لا تحذف الروابط القديمة المنشورة.
- الأيقونات تنحط بـ`/home/ubuntu/alaa-store/icons/` وروابطها `…/alaa-store/icons/<name>.png`.

## إصدارات متعددة لنفس التطبيق (زر «الإصدارات»)

بصفحة كل تطبيق في زر «الإصدارات» تحت أزرار التثبيت/التحديث ورجوع، بيفتح قائمة بكل الإصدارات (الأحدث فوق) والمستخدم بيختار أي واحد وبينزّله بنفس فحص SHA256. لتفعيلها ضيف مصفوفة `versions` اختيارية لإدخال التطبيق:

```json
"versions": [
  {"versionName": "96", "versionCode": 96, "sizeBytes": 67331539,
   "apkUrl": "https://…/Universe8k-v96-test.apk", "sha256": "…", "test": true},
  {"versionName": "95", "versionCode": 95, "sizeBytes": 67331642,
   "apkUrl": "https://…/Universe8k-v95.apk", "sha256": "…"}
]
```

- الحقول الأساسية بالإدخال بتضل الإصدار الحالي/المستقر، وهي يلي بتحدد زر «تحديث». الإصدار التجريبي (`"test": true`، بيطلع عليه شارة «تجريبي») حطّو بس بـ`versions` حتى ما يوصل كتحديث للكل.
- اختيارياً `labelAr`/`labelEn` لاسم مخصص للإصدار بالقائمة.
- إذا ما في `versions`، القائمة بتعرض الإصدار الأساسي لحالو.
- تنزيل إصدار أقدم من المثبّت: أندرويد بيرفضو، والمتجر بيشرح للمستخدم إنو لازم يحذف الحالي أولاً.

## البناء

```bash
./build.sh   # aapt2 + javac + d8 + zipalign + apksigner -> out/AlaaStore-<version>.apk
```

الأدوات (JDK 17 + build-tools 34 + platform android-34) تحت `~/workspace/.toolchain`. مفتاح التوقيع ثابت وخاص — ما بينرفع على Git أبداً (انظر `.gitignore`).

## الاختبار

`.github/workflows/emulator-test.yml` بيبني نسخ اختبار بمفتاح مؤقت وبيشغّل محاكي Android TV (1920×1080): تنقّل بالريموت، تثبيت، كشف تحديث، رفض SHA غلط، تحديث ذاتي. الصور والسجل بينحطوا بفرع `test-results`.

الخط: Tajawal من Google Fonts (رخصة OFL مرفقة مع الخطوط).
