# أسفار — Asfar

<div align="center">

**قارئ كتب PDF حديث لأندرويد مبني بـ Jetpack Compose وMaterial 3 Expressive فوق محرك OpenReadEra (`erapdf`)**

![Platform](<https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%E2%80%9337)-3DDC84>)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF)
![Compose](https://img.shields.io/badge/Material%203%20Expressive-1.5.0-4285F4)
![ABI](https://img.shields.io/badge/ABI-arm64--v8a-orange)
![License](https://img.shields.io/badge/License-AGPL--3.0--or--later-blue)

**[العربية](README.md) | [English](README.en.md)**

</div>

---

## عن المشروع

**أسفار (`Asfar`)** هو تطبيق أندرويد مفتوح المصدر لقراءة وإدارة كتب PDF بتصميم **Material 3 Expressive** ودعم أصيل للغة العربية (`RTL`) والإنجليزية (`LTR`). يركّز على:

- **استقرار القراءة:** تشغيل محرك **OpenReadEra (`erapdf`)** في عملية مستقلة معزولة حتى لا تؤثر أخطاء ملفات PDF التالفة على استقرار التطبيق.
- **تعليقات قياسية محمولة:** حفظ التظليلات والملاحظات والرسوم والنصوص داخل ملف الـ PDF نفسه وفق معيار **ISO 32000-1** لتظهر وتعمل مباشرةً في تطبيقات مثل Adobe Acrobat وXodo وChrome.
- **تجربة عربية متكاملة:** واجهة `RTL` كاملة، خط **IBM Plex Sans Arabic**، تشكيل الحروف العربية داخل تعليقات `FreeText` (`Type0 / Identity-H`)، وبحث يطبّع الأحرف العربية ويتجاهل التشكيل.

---

## لقطات من التطبيق

|                                      المكتبة                                       |                                      القارئ                                      |                                       الإعدادات                                       |
| :--------------------------------------------------------------------------------: | :------------------------------------------------------------------------------: | :-----------------------------------------------------------------------------------: |
| <img src="docs/screenshots/library.jpg" alt="شاشة المكتبة في أسفار" width="240" /> | <img src="docs/screenshots/reader.jpg" alt="شاشة القارئ في أسفار" width="240" /> | <img src="docs/screenshots/settings.jpg" alt="شاشة الإعدادات في أسفار" width="240" /> |

---

## المميزات الرئيسية

- **المكتبة (`:feature:library`):**
  - ثلاثة أوضاع لمصدر الكتب: إضافة يدوية (`SAF` أو `ACTION_VIEW`)، اختيار مجلد بمجلداته الفرعية، أو عرض كل ملفات PDF في الجهاز — مع الإبقاء دائماً على الكتب المضافة يدوياً عند تبديل الأوضاع ومنع التكرار.
  - تحديد متعدد لإدارة المجموعات أو الإزالة الجماعية، مع استخراج تلقائي للغلاف والعنوان والمؤلف وعدد الصفحات.
  - بطاقة متابعة القراءة، مجموعات، عرض شبكة/قائمة، بحث، تصفية حسب حالة القراءة، وترتيب.
  - تنظيف تلقائي لسجلات الكتب المحذوفة من الجهاز دون المساس بالملفات الأصلية عند الإزالة اليدوية.

- **القارئ (`:feature:reader`):**
  - تمرير عمودي مستمر أو تقليب أفقي (`RTL` / `LTR`) مع حفظ الموضع الدقيق داخل الصفحة، شريط تنقل جانبي، وتكبير حتى `4x`.
  - تحديد ونسخ النص من الكتب المصوّرة (`OCR`) محلياً دون إنترنت عبر نموذج **Waraqa INT8** (`ONNX Runtime`) مع دمج الفقرات بذكاء.
  - قص حواف ذكي مسبق (`orecrop`)، أولوية ذكية لرسم الصفحات، أنماط ألوان (نهاري / دافئ / ليلي / OLED / مخصص)، عكس الصور، وتحكم بالسطوع.
  - فهرس الكتاب، علامات مرجعية، بحث داخل الكتاب، وضع إعادة التدفق (`Reflow`)، ودعم الملفات المحمية بكلمة مرور _(لا تُحفظ كلمات المرور على التخزين)_.

- **التظليل والتعليقات داخل PDF:**
  - تحديد النص (مع إبقائه نشطاً عند النسخ)، تظليل، تسطير، شطب، قلم رسم، قلم تظليل حر (`Darken` بدون تغميق التراكب)، ملاحظة لاصقة، نص حر عربي/إنجليزي (`FreeText`)، ممحاة، مع تراجع/إعادة (`Undo / Redo`).
  - نسخ النص المظلّل، عرض أيقونة مدمجة للتعليقات على التظليلات، وتحميل التعليقات فوراً عند فتح الكتاب.
  - حفظ تدريجي آمن (`Incremental Save`) مع خيار «حفظ نسخة» للملفات المخصّصة للقراءة فقط.

- **الإعدادات (`:feature:settings`):**
  - تبديل مصدر الكتب (يدوي / مجلد / كل الملفات) مع إدارة الأذونات وإعادة الفحص.
  - أوضاع المظهر (`النظام / فاتح / داكن / OLED`)، الألوان الديناميكية، ولوحات ألوان متعددة.
  - تبديل فوري للغة (`النظام / العربية / English`)، إعدادات القراءة والتعليقات الافتراضية، مسح الكاش، وقسم التراخيص.

---

## هيكل المشروع

يتبع المشروع معمارية **Multi-Module** مع **Hilt** و**Room** و**DataStore** و**Navigation Compose**:

```text
Asfar/
├── app/                     # نقطة الدخول، التنقل، ومعالجة ACTION_VIEW
├── core/
│   ├── model/               # نماذج البيانات النقية (Kotlin JVM)
│   ├── designsystem/        # السمة (M3 Expressive)، الخطوط، الأيقونات، والمكونات
│   ├── database/            # قاعدة بيانات Room وماسح ملفات PDF في المجلدات/الجهاز
│   ├── datastore/           # إعدادات المستخدم (Preferences DataStore)
│   └── reader-engine/       # جسر IPC + بناء erapdf، إضافات C++، ونموذج Waraqa OCR
├── feature/
│   ├── library/             # شاشة المكتبة
│   ├── reader/              # شاشة القارئ وأدوات التعليقات
│   └── settings/            # شاشة الإعدادات
├── third_party/
│   └── OpenReadEra/         # مصدر OpenReadEra (erapdf حالياً + eraepub وتبعياته للمستقبل)
└── docs/
    └── screenshots/         # لقطات شاشة للتطبيق
```

> [!NOTE]
> يعمل `erapdf` كعملية منفصلة معزولة تُعبّأ باسم `lib/arm64-v8a/liberapdf.so` (محاذاة `16 KB`) وتتواصل مع التطبيق عبر أنبوبي FIFO ومقبس `AF_UNIX` (`SCM_RIGHTS`).
> تنحصر التعديلات داخل `third_party/OpenReadEra/` في 3 ملفات فقط (`StProtocol.h` و`EraPdfBridge.{h,cpp}`)، بينما تقع إضافات التعليقات وتشكيل العربية وبناء NDK داخل `core/reader-engine/src/main/cpp/`.

---

## المتطلبات والبناء

### المتطلبات

- **Android Studio** حديث متوافق مع **AGP `9.5.3`** و**Gradle `9.6.0`** (المشروع يستخدم `Kotlin 2.2.10` و`Java 11` كهدف Bytecode).
- **Android SDK** يتضمن **API 37** (`minSdk = 24`، `compileSdk / targetSdk = 37`).
- **Android NDK r27d (`27.3.13750724`)** من `SDK Manager → SDK Tools → NDK (Side by side)`.
- جهاز أندرويد بمعمارية **`arm64-v8a`**.
  > لتجربة المشروع على محاكي `x86_64`، أضف `"x86_64"` إلى `abiFilters` في `app/build.gradle.kts` و`core/reader-engine/build.gradle.kts` و`core/reader-engine/src/main/cpp/Application.mk`.

### خطوات البناء

```bash
# 1. استنساخ المشروع
git clone https://github.com/mnaggarse/asfar.git
cd asfar

# 2. تشغيل الاختبارات وبناء Debug APK
./gradlew :core:model:test :core:reader-engine:testDebugUnitTest :app:assembleDebug

# 3. التثبيت على الجهاز
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

لبناء نسخة Release:

```bash
./gradlew :app:assembleRelease
```

يتعرف [core/reader-engine/build.gradle.kts](core/reader-engine/build.gradle.kts) تلقائياً على مسار الـ NDK من `ndk.dir` أو `sdk.dir` في `local.properties`، أو من متغيري البيئة `ANDROID_NDK_HOME` / `ANDROID_HOME`، ويشغّل مهمة `buildEraPdfExecutable` تلقائياً أثناء البناء.

---

## الترخيص والاعتمادات

هذا المشروع مرخّص تحت **`GNU AGPL-3.0-or-later`** — راجع ملف [LICENSE](LICENSE) للتفاصيل الكاملة.

يعتمد المشروع على البرمجيات مفتوحة المصدر التالية:

- **محرك OpenReadEra** (`erapdf` / `orecrop` / MuPDF / FreeType / libjpeg-turbo / jbig2dec / OpenJPEG) — مرخّص تحت **`GNU AGPL-3.0-or-later`**.
  المصدر الأصلي: https://readera.org/book-reader/OpenReadEra
- **خط IBM Plex Sans Arabic** — مرخّص تحت **`SIL Open Font License 1.1`**.
- **Waraqa OCR / ONNX Runtime** — مرخّصة تحت **`Apache License 2.0`**.
- **AndroidX, Jetpack Compose (Material 3 Expressive), Room, DataStore, Hilt** — مرخّصة تحت **`Apache License 2.0`**.

> عند إعادة توزيع هذا التطبيق أو أي نسخة معدّلة منه، يُرجى الالتزام بمتطلبات **`AGPL-3.0-or-later`** وتوفير الكود المصدري الكامل (بما يشمل التعديلات المبنية على `OpenReadEra`).
