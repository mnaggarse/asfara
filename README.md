# كتبي — Kotoby

<div align="center">

**قارئ كتب PDF حديث لأندرويد مبني بـ Jetpack Compose وMaterial 3 Expressive فوق محرك OpenReadEra (`erapdf`)**

يدعم اللغة العربية (`RTL`) والإنجليزية (`LTR`)، وقص الحواف الذكي المسبق، وتغيير ألوان الصفحات، والتظليل والتعليق **القياسي المحفوظ داخل ملف الـ PDF نفسه** (`ISO 32000-1`) — بما في ذلك النصوص الحرة العربية المضمّنة وقلم التظليل الحر بوضع الدمج `Darken`.

![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%E2%80%9337)-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF)
![Compose](https://img.shields.io/badge/Material%203%20Expressive-1.5.0-4285F4)
![ABI](https://img.shields.io/badge/ABI-arm64--v8a-orange)
![Engine](https://img.shields.io/badge/Engine-OpenReadEra%20%2F%20erapdf-informational)

</div>

---

## فهرس المحتويات

- [فكرة المشروع](#فكرة-المشروع)
- [المميزات الرئيسية](#المميزات-الرئيسية)
- [البنية المعمارية](#البنية-المعمارية)
- [هيكل المشروع](#هيكل-المشروع)
- [التقنيات والإصدارات المستخدمة](#التقنيات-والإصدارات-المستخدمة)
- [متطلبات التشغيل والبناء](#متطلبات-التشغيل-والبناء)
- [خطوات البناء والتشغيل](#خطوات-البناء-والتشغيل)
- [الاختبارات](#الاختبارات)
- [آلية العمل الداخلية (تفاصيل مهمة)](#آلية-العمل-الداخلية-تفاصيل-مهمة)
- [التراخيص والاعتمادات](#التراخيص-والاعتمادات)
- [ملاحظات حالية وخارطة الطريق](#ملاحظات-حالية-وخارطة-الطريق)

---

## فكرة المشروع

**كتبي (`Kotoby`)** هو تطبيق أندرويد مفتوح المصدر لقراءة وإدارة كتب PDF بأسلوب تصميم عصري (**Material 3 Expressive**)، يركز على ثلاث ركائز أساسية:

1. **سرعة واستقرار القراءة**: الاعتماد على محرك **OpenReadEra (`erapdf` / MuPDF / `orecrop`)** في عملية منفصلة معزولة (**Subprocess**) حتى لا يؤثر أي خطأ في معالجة ملف PDF معقد أو تالف على استقرار التطبيق نفسه.
2. **تظليل وتعليقات قياسية متوافقة مع الجميع**: بدلاً من تخزين التظليلات في قاعدة بيانات داخل التطبيق فقط، يحفظ **كتبي** كل تظليل وملاحظة ورسم ونص عربي **داخل ملف الـ PDF نفسه** وفق معيار **ISO 32000-1** بحيث تظهر وتعمل مباشرةً عند فتح الملف في تطبيقات مثل **Xodo** و**Adobe Acrobat** و**Chrome**.
3. **تجربة عربية أصيلة**: دعم كامل لاتجاه **RTL**، خط **IBM Plex Sans Arabic** في الواجهة وفي تعليقات **FreeText** داخل ملفات PDF عبر تشكيل الحروف العربية وتضمين الخط (`Type0 / Identity-H`)، وبحث يدعم تطبيع الأحرف العربية وإزالة التشكيل.

---

## المميزات الرئيسية

### 1. المكتبة وإدارة الكتب (`:feature:library`)
- **استيراد الكتب من تخزين الجهاز** عبر **Storage Access Framework (`SAF`)** باختيار ملف واحد أو عدة ملفات مع أخذ صلاحيات قراءة/كتابة دائمة (`Persistable URI Permissions`).
- **دعم فتح الملفات مباشرة من الخارج** عبر نية `ACTION_VIEW` لملفات `application/pdf`.
- **استخراج تلقائي** لعنوان الكتاب والمؤلف وعدد الصفحات وصورة الغلاف (الصفحة الأولى) باستخدام عملية `erapdf` المعزولة.
- **التحقق التلقائي من الملفات المفقودة**: عند عودة التطبيق للواجهة (`ON_RESUME`)، يتم التحقق من وجود ملفات PDF الأصلية وإزالة السجلات والأغلفة المؤقتة فقط إذا حُذف الملف الأصلي فعلياً (دون حذف عند أخطاء I/O العابرة). الحذف اليدوي من المكتبة لا يحذف الملف الأصلي أبداً.
- **بطاقة «متابعة القراءة»** في مقدمة المكتبة — تظهر **فقط** بعد فتح كتاب فعلياً (`lastOpenedAtEpochMs != null`)، مع عرض الغلاف، العنوان، المؤلف، رقم الصفحة / إجمالي الصفحات، النسبة المئوية، شريط تقدم متموج (`LinearWavyProgressIndicator`)، وزر **«متابعة القراءة من صفحة X»**.
- **تبديل طريقة العرض** بين **شبكة (Grid)** و**قائمة (List)** من الشريط العلوي، مع تمييز الكتاب المفتوح حالياً بإطار وخلفية بارزة.
- **تصفية وبحث وترتيب**:
  - شريط تصنيفات بحالة الكتاب باستخدام **Connected `ButtonGroup`** (**الكل / قيد القراءة / مكتمل / لم يُقرأ**).
  - زر **المفضلة** (أيقونة قلب) في الشريط العلوي لفلترة الكتب المفضلة، مع زر قلب داخل كل بطاقة.
  - شاشة بحث كاملة (`ExpandedFullScreenSearchBar`) بالاسم أو المؤلف.
  - ترتيب حسب: الأحدث قراءة، الاسم، نسبة التقدم، أو تاريخ الإضافة.
- **خيارات الكتاب بالضغط المطول** (`combinedClickable`): إدارة المجموعات، إعادة التسمية، أو الإزالة من المكتبة.

### 2. القارئ (`:feature:reader`)
- **وضعان للتصفح** قابلان للتبديل لكل كتاب: **تمرير عمودي مستمر** و**تقليب أفقي** (`RTL` أو `LTR`).
- **حساب الصفحة من منتصف الشاشة** (`viewportCenter`) لضمان دقة مؤشر التقدم والعلامات المرجعية، مع معالجة الصفحة الأخيرة القصيرة.
- **رافعة تقليب جانبية على يسار الشاشة** (`VerticalPageScrubberHandle`): مثبتة دائماً على الحافة اليسرى الفعلية (`AbsoluteAlignment.CenterLeft`) بغض النظر عن لغة الواجهة، تنزلق وتختفي مع الأشرطة، وتعرض مؤشر **`صفحة / إجمالي الصفحات`** بجانب المقبض أثناء الظهور والسحب بسلاسة بدون انقطاع.
- **قص الحواف الذكي المسبق (`orecrop`)**: يتم حساب أبعاد وقص الصفحات المحيطة **مسبقاً** (`prefetchAround` بنطاق `-2` إلى `+4` بالإضافة إلى `beyondViewportPageCount = 1` أفقياً) قبل دخولها الشاشة لمنع أي حركة أو قفز أثناء التمرير.
- **فصل قوائم التحكم**:
  - زر **القص والتصفح**: القص الذكي التلقائي (`orecrop`) + وضع التصفح + اتجاه القراءة.
  - زر **الألوان والسطوع**: أنماط (**نهاري / سيبيا / ليلي / أسود OLED / مخصص**)، عكس الصور، شريط السطوع، وزر **«تلقائي»** لاستعادة سطوع النظام (`BRIGHTNESS_OVERRIDE_NONE`).
- **شريط علوي وسفلي معتمين ومثبتين** (`FlexibleBottomAppBar` ملاصق لأسفل الشاشة ويمتد خلف شريط التنقل).
- **ميزات قراءة إضافية**:
  - تكبير/تصغير بالإصبعين وسحب ونقر مزدوج للتكبير (`1x` – `4x`).
  - **فهرس الكتاب (TOC)**، **العلامات المرجعية**، و**إدارة التظليلات** في لوحة واحدة.
  - **بحث داخل الكتاب** مع تطبيع الأحرف العربية (تجاهل التشكيل والتطويل، توحيد الألف والياء والتاء المربوطة).
  - **وضع إعادة التدفق (`PDF Reflow`)** مع التحكم بحجم الخط ودعم اتجاه كل فقرة (`RTL`/`LTR`).
  - تحديد النص والنسخ والمشاركة والتظليل السريع.
  - دعم **إبقاء الشاشة مضاءة** وتقليب الصفحات بـ **أزرار الصوت**.
  - دعم **ملفات PDF المحمية بكلمة مرور**.

### 3. التظليل والتعليقات القياسية داخل الـ PDF
- **الأدوات المدعومة** (في صف واحد أنيق فوق الشريط السفلي مع **زر اختيار لون** و**زر حجم القلم**):
  - **تحديد النص** (`Select Text`)
  - **تظليل النص** (`Highlight` — مع `QuadPoints` و`/AP`)
  - **تسطير** (`Underline`)
  - **شطب** (`StrikeOut`)
  - **قلم رسم عادي** (`Ink` — حجم قابل للتعديل `1..10 pt`)
  - **قلم تظليل حر** (`INK_HIGHLIGHT` — يُحفظ كـ `/Subtype /Ink` قياسي، بحجم قابل للتعديل **`4..36 pt`**، وشفافية **`100%`** مع وضع الدمج **`/BM /Darken`**)
  - **ملاحظة لاصقة** (`Sticky Note` / `/Text`)
  - **نص حر عربي/إنجليزي** (`FreeText` مع خط مضمّن وتشكيل عربي كامل)
  - **ممحاة** (`Eraser`)
- **عدم تغميق التظليلات المتراكبة**: استخدام وضع الدمج **`/BM /Darken`** بدلاً من `Multiply` بشفافية `100%` يضمن أن:
  - النص الأسود يبقى حاداً تماماً كأن التظليل تحته.
  - تراكب أي عدد من التظليلات من نفس اللون يعطي نفس اللون الثابت (`min(color, color) = color`).
- **التراجع والإعادة (`Undo / Redo`)** مباشرةً من الشريط السفلي.
- **حفظ تلقائي ذكي وآمن**:
  - حفظ تدريجي (`Incremental Save`) على نسخة عمل مؤقتة ثم كتابة آمنة للملف الأصلي مع تأخير بسيط (`debounce`) وحفظ إجباري عند `ON_STOP` وعند الرجوع للمكتبة.
  - في حال كان مزوّد التخزين للقراءة فقط، يوفر التطبيق خيار **«حفظ نسخة»** (`CreateDocument`).

### 4. الإعدادات (`:feature:settings`)
منظمة في **7 قوائم مقسمة (`SegmentedListItem`)** بخلفية واضحة التباين (`surfaceContainer`) وحركات نابضية:
1. **المظهر والسمة**: الوضع (`النظام / فاتح / داكن / OLED`)، الألوان الديناميكية (`Android 12+`)، و3 لوحات ألوان (**أدبي دافئ / أزرق حبري / أخضر هادئ**).
2. **اللغة**: قائمة اختيار منسدلة (`Select` / `DropdownMenu`) بين **النظام / العربية / English** مع تبديل فوري عبر `AppCompatDelegate`.
3. **التصفح والتخطيط**: وضع التصفح واتجاه القراءة الافتراضيان.
4. **ألوان الصفحات والقص**: لون الصفحات الافتراضي، القص التلقائي، عكس الصور.
5. **الشاشة والتحكم**: إبقاء الشاشة مضاءة، تقليب الصفحات بأزرار الصوت.
6. **التخزين والكاش**: عرض حجم الملفات المؤقتة وزر مسحها.
7. **حول التطبيق**: رقم الإصدار والتراخيص مفتوحة المصدر (`AGPL-3.0-or-later`, `SIL OFL 1.1`, `Apache 2.0`).

### 5. الأمان والاستقرار
- **لا يتم حفظ كلمات مرور PDF أبداً** على التخزين؛ تُحفظ في الذاكرة فقط كـ `CharArray` وتُصفّر بـ `'\u0000'` عند إغلاق الجلسة.
- **عزل المحرك الأصلي**: يعمل `erapdf` كعملية منفصلة مع صلاحيات مقيدة لأنابيب FIFO والتحقق من المسارات (`..` مرفوضة) وتقييد أبعاد التصيير.
- **ذاكرة محدودة ومنضبطة**: كاش `LruCache` للصور بحجم `48 MB`، وتحرير الصفحات البعيدة من ذاكرة `erapdf`.

---

## البنية المعمارية

يتبع المشروع معمارية **Multi-Module Clean Architecture** مع نمط **MVI/MVVM** (`StateFlow`) وحقن الاعتماديات عبر **Hilt**:

```mermaid
flowchart TD
    App[":app (Navigation & Intents)"] --> Lib[":feature:library"]
    App --> Rdr[":feature:reader"]
    App --> Set[":feature:settings"]

    Lib --> DS[":core:designsystem"]
    Lib --> DB[":core:database (Room)"]
    Lib --> Prefs[":core:datastore (Preferences)"]
    Lib --> Eng[":core:reader-engine"]

    Rdr --> DS
    Rdr --> DB
    Rdr --> Prefs
    Rdr --> Eng

    Set --> DS
    Set --> Prefs
    Set --> Eng

    DB --> Model[":core:model"]
    Prefs --> Model
    DS --> Model
    Eng --> Model

    Eng -->|"FIFO Pipes + AF_UNIX SCM_RIGHTS"| Sub["liberapdf.so (Isolated OpenReadEra Process)"]
```

- **`:app`**: نقطة الدخول `KotobyApp` (`@HiltAndroidApp`) و`MainActivity` (`AppCompatActivity` لدعم تغيير اللغة الفوري)، والتنقل الآمن بالأنواع (`Navigation Compose`) بين `LibraryRoute` و`ReaderRoute(bookId)` و`SettingsRoute`، ومعالجة `ACTION_VIEW`.
- **`:core:model`**: نماذج النطاق النقية (Kotlin JVM بدون اعتماديات Android) + اختبارات وحدة.
- **`:core:designsystem`**: نظام التصميم `KotobyTheme` المبني على `MaterialExpressiveTheme` و`MotionScheme.expressive()`، الألوان، الخطوط (`IBM Plex Sans Arabic` + `*Emphasized`)، الأشكال (`largeIncreased`, `extraLargeIncreased`)، الأيقونات المخصصة الخفيفة (`KotobyIcons`)، والمكونات المشتركة.
- **`:core:database`**: قاعدة بيانات **Room** (`BookEntity`, `CollectionEntity`, `BookCollectionCrossRef`, `BookmarkEntity`) و`RoomLibraryRepository`.
- **`:core:datastore`**: مستودع الإعدادات عبر **Preferences DataStore**.
- **`:core:reader-engine`**: جسر **IPC** (`StProtocol`, `EraPdfProcess`) وإدارة الجلسات (`PdfDocumentSession`, `PdfEngineManager`) ومهمة Gradle (`buildEraPdfExecutable`) التي تبني `erapdf` وتدمجه كـ `lib/arm64-v8a/liberapdf.so`.
- **`:feature:library`**: شاشة المكتبة و`LibraryViewModel`.
- **`:feature:reader`**: شاشة القارئ، لوحة الرسم والتظليل (`ReaderPageCanvas`)، القوائم السفلية (`ReaderSheets`)، و`ReaderViewModel`.
- **`:feature:settings`**: شاشة الإعدادات و`SettingsViewModel`.

---

## هيكل المشروع

```text
Kotoby/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/com/mnaggarse/kotoby/
│       │   ├── KotobyApp.kt
│       │   └── MainActivity.kt
│       └── res/ (values, values-ar, mipmap-*, drawable)
├── core/
│   ├── model/
│   │   ├── src/main/kotlin/.../core/model/
│   │   │   ├── AnnotationModels.kt
│   │   │   ├── Book.kt
│   │   │   └── ReaderSettings.kt
│   │   └── src/test/kotlin/.../BookModelsTest.kt
│   ├── designsystem/
│   │   └── src/main/
│   │       ├── kotlin/.../core/designsystem/
│   │       │   ├── components/ExpressiveComponents.kt
│   │       │   ├── icons/KotobyIcons.kt
│   │       │   └── theme/{Color,Shape,Theme,Type}.kt
│   │       └── res/font/ibm_plex_sans_arabic_{regular,medium,semibold,bold}.ttf
│   ├── database/
│   │   └── src/main/kotlin/.../core/database/
│   │       ├── KotobyDatabase.kt
│   │       ├── dao/Daos.kt
│   │       ├── di/DatabaseModule.kt
│   │       ├── entity/Entities.kt
│   │       └── repository/LibraryRepository.kt
│   ├── datastore/
│   │   └── src/main/kotlin/.../core/datastore/SettingsRepository.kt
│   └── reader-engine/
│       ├── build.gradle.kts          # مهمة buildEraPdfExecutable (ndk-build)
│       └── src/
│           ├── main/
│           │   ├── assets/fonts/IBMPlexSansArabic-Regular.ttf
│           │   ├── cpp/
│           │   │   ├── Android.mk
│           │   │   ├── Application.mk
│           │   │   ├── ArabicShaper.{h,cpp}
│           │   │   └── EraPdfAnnotations.cpp
│           │   └── kotlin/.../core/readerengine/
│           │       ├── PdfDocumentSession.kt
│           │       ├── PdfEngineManager.kt
│           │       └── ipc/{EraPdfProcess,StProtocol}.kt
│           └── test/kotlin/.../StProtocolTest.kt
├── feature/
│   ├── library/src/main/kotlin/.../feature/library/{LibraryScreen,LibraryViewModel}.kt
│   ├── reader/src/main/kotlin/.../feature/reader/{ReaderScreen,ReaderViewModel,ReaderPageCanvas,ReaderSheets}.kt
│   └── settings/src/main/kotlin/.../feature/settings/{SettingsScreen,SettingsViewModel}.kt
├── OpenReadEra/                      # المصدر الأصلي لـ OpenReadEra (AGPL-3.0-or-later)
│   ├── erapdf/                       # EraPdfBridge.{h,cpp} (تعديلات طفيفة لتمرير أوامر IPC الجديدة)
│   ├── orebridge/                    # StProtocol.h (تعريف أوامر IPC 94..108)
│   ├── orecrop/                      # القص الذكي التلقائي للهوامش
│   ├── freetype/
│   └── jpeg-turbo/
├── gradle/libs.versions.toml
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

---

## التقنيات والإصدارات المستخدمة

| التقنية / المكتبة | الإصدار |
|---|---|
| Gradle Wrapper | `9.6.0` |
| Android Gradle Plugin (`AGP`) | `9.5.3` (يدعم Kotlin المدمج) |
| Kotlin | `2.2.10` |
| `compileSdk` / `targetSdk` / `minSdk` | `37` / `37` / `24` (Android 7.0+) |
| `JavaVersion` (Bytecode target) | `11` |
| Android NDK | **r27d (`27.3.13750724`)** |
| ABI المستهدف | **`arm64-v8a`** (لأصغر حجم APK) |
| Jetpack Compose BOM | `2026.02.01` |
| `androidx.compose.material3` | **`1.5.0`** (مثبت صراحةً لـ M3 Expressive) |
| `androidx.graphics:graphics-shapes` | `1.1.0` |
| Navigation Compose | `2.9.5` |
| Hilt / KSP | `2.59.2` / `2.3.16` |
| Room | `2.8.5` |
| DataStore Preferences | `1.1.7` |
| Kotlinx Coroutines / Serialization | `1.10.2` / `1.9.0` |
| AppCompat / DocumentFile | `1.7.1` / `1.0.0` |
| الخط المضمّن | `IBM Plex Sans Arabic` (SIL OFL 1.1) |

---

## متطلبات التشغيل والبناء

قبل بناء المشروع، تأكد من توفر ما يلي على جهازك:

1. **Android Studio** حديث متوافق مع **AGP `9.5.3`** و**Gradle `9.6.0`** (ويضم JDK متوافق؛ المشروع يستخدم حالياً JBR JDK 25 من Android Studio).
2. **Android SDK** يتضمن المنصة **API 37** (`compileSdk = 37`).
3. **Android NDK r27d (`27.3.13750724`)** — يمكنك تثبيته من داخل Android Studio:
   `Settings → Languages & Frameworks → Android SDK → SDK Tools → NDK (Side by side)` مع اختيار `27.3.13750724`.
4. **جهاز أندرويد فعلي بمعمارية `arm64-v8a`** (بسبب اقتصار `abiFilters` على `arm64-v8a`).
   > لتجربته على محاكي `x86_64`، أضف `"x86_64"` إلى `abiFilters` في `app/build.gradle.kts` و`core/reader-engine/build.gradle.kts` و`core/reader-engine/src/main/cpp/Application.mk`.

> [!IMPORTANT]
> يوجد حالياً مسار ثابت لـ `ndkDir` داخل [core/reader-engine/build.gradle.kts](core/reader-engine/build.gradle.kts):
> ```kotlin
> val ndkDir = "/home/mahmoud/Android/Sdk/ndk/27.3.13750724"
> ```
> **عدّل هذا السطر ليطابق مسار الـ NDK على جهازك** قبل تشغيل البناء (مثلاً على Windows: `C:/Users/<User>/AppData/Local/Android/Sdk/ndk/27.3.13750724` أو على macOS: `/Users/<User>/Library/Android/sdk/ndk/27.3.13750724`).

---

## خطوات البناء والتشغيل

### 1. استنساخ المشروع
```bash
git clone https://github.com/mnaggarse/kotoby.git
cd kotoby
```

### 2. ضبط مسار SDK وNDK
- أنشئ ملف `local.properties` (أو افتح المشروع في Android Studio ليتم إنشاؤه تلقائياً) محتوياً على `sdk.dir=...`.
- حدّث `ndkDir` في `core/reader-engine/build.gradle.kts` لمسار NDK `27.3.13750724` لديك.

### 3. بناء الـ APK وتشغيل الاختبارات
يقوم Gradle تلقائياً بتشغيل مهمة `buildEraPdfExecutable` لبناء `erapdf` وتعبئته كـ `lib/arm64-v8a/liberapdf.so` متوافقاً مع محاذاة **16 KB** (`0x4000`):

```bash
# تشغيل اختبارات الوحدة وبناء Debug APK
./gradlew :core:model:test :core:reader-engine:testDebugUnitTest :app:assembleDebug

# أو بناء نسخة Release المحسّنة
./gradlew :app:assembleRelease
```

الناتج:
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

### 4. التثبيت على الجهاز
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

أو افتح المشروع مباشرةً في **Android Studio** واضغط **Run** بعد توصيل هاتف `arm64-v8a`.

---

## الاختبارات

### اختبارات الوحدة الحالية
- `core/model/src/test/.../BookModelsTest.kt`: اختبار حساب تقدم القراءة وحالة الكتاب، تقييد هوامش القص، تقاطع واحتواء المستطيلات المطبّعة، وتحويل `AnnotationType` ذهاباً وإياباً.
- `core/reader-engine/src/test/.../StProtocolTest.kt`: اختبار ترميز وفك ترميز بروتوكول الاتصال `StProtocol`.

```bash
./gradlew :core:model:test :core:reader-engine:testDebugUnitTest
```

### قائمة تحقق مقترحة للاختبار اليدوي على الهاتف
- استيراد كتب عربية وإنجليزية (مفرد ومتعدد) وفتح PDF من خارج التطبيق (`ACTION_VIEW`).
- حذف ملف PDF أصلي من مدير الملفات ثم العودة للتطبيق والتأكد من إزالة السجل تلقائياً.
- تجربة القص الذكي أثناء التمرير السريع للتأكد من جاهزية القص قبل ظهور الصفحة.
- إضافة **تظليل نص**، **قلم تظليل حر** بأحجام مختلفة، **تراكب تظليلين من نفس اللون** (ثبات اللون)، **رسم**، **ملاحظة**، و**نص حر عربي**، ثم إعادة فتح الملف داخل **Xodo** أو **Adobe Acrobat** للتأكد من العرض القياسي.
- تجربة ملف PDF محمي بكلمة مرور، وملف للقراءة فقط (خيار «حفظ نسخة»).
- تجربة تبديل اللغة (العربية / الإنجليزية) والأوضاع (فاتح / داكن / OLED / ديناميكي).

---

## آلية العمل الداخلية (تفاصيل مهمة)

### 1. لماذا يُعبّأ `erapdf` باسم `liberapdf.so`؟
يتطلب أندرويد الحديث أن تكون الملفات التنفيذية ضمن `nativeLibraryDir` حتى تُمنح صلاحية التنفيذ. لذلك يُبنى `erapdf` كملف **PIE AArch64** محاذى لـ **16 KB** ويُعبّأ باسم `lib/arm64-v8a/liberapdf.so` مع تفعيل:
- `packaging.jniLibs.useLegacyPackaging = true` في `app/build.gradle.kts`
- `android:extractNativeLibs="true"` في `app/src/main/AndroidManifest.xml`

يتواصل Kotlin مع العملية المعزولة عبر أنبوبي FIFO (مع فتح أنبوب الاستجابة أولاً لتجنب Deadlock) ومقبس `AF_UNIX` مجرد (`SCM_RIGHTS`) لتمرير واصف الملف (`FD`).

### 2. أوامر IPC المضافة إلى `OpenReadEra`
في [StProtocol.h](OpenReadEra/orebridge/include/StProtocol.h) و`EraPdfBridge.{h,cpp}` و[EraPdfAnnotations.cpp](core/reader-engine/src/main/cpp/EraPdfAnnotations.cpp):

| الكود | الأمر | الوظيفة |
|---|---|---|
| `94` | `CMD_REQ_PDF_GET_ANNOTS` | جلب التعليقات (صفحة محددة أو الكتاب بالكامل) |
| `96` | `CMD_REQ_PDF_ADD_ANNOT` | إضافة تعليق/تظليل مع توليد `/AP` قياسي |
| `98` | `CMD_REQ_PDF_UPDATE_ANNOT` | تعديل اللون/النص وإعادة بناء `/AP` مع الحفاظ على `Darken` |
| `100` | `CMD_REQ_PDF_DELETE_ANNOT` | حذف تعليق |
| `102` | `CMD_REQ_PDF_SAVE` | حفظ تدريجي (`do_incremental`) مع تراجع للحفظ الكامل عند الحاجة |
| `104` | `CMD_REQ_PDF_META` | جلب العنوان والمؤلف والموضوع |
| `106` | `CMD_REQ_PDF_GET_DIRTY` | فحص وجود تعديلات غير محفوظة |
| `108` | `CMD_REQ_PDF_SET_ANNOT_FONT` | تمرير مسار `IBMPlexSansArabic-Regular.ttf` لـ `FreeText` |

### 3. النص العربي في `FreeText`
بما أن `pdf_set_free_text_details` في MuPDF يعتمد على خط Helvetica (`WinAnsiEncoding`) غير الداعم للعربية، يضمّن `EraPdfAnnotations.cpp` خط **`IBMPlexSansArabic-Regular.ttf`** كخط **`/Type0` (`/Identity-H`) + `/CIDFontType2` + `/ToUnicode` CMap** باستخدام FreeType، مع **`ArabicShaper.cpp`** الذي يعالج وصل الحروف (Presentation Forms-B)، وصلة اللام ألف، تجاهل التشكيل عند الحساب، عكس الاتجاه (BiDi)، وعكس الأقواس، وحفظ `/Contents` بترميز **UTF-16BE**.

### 4. التعديلات داخل `OpenReadEra/`
تم إبقاء التعديلات على المصدر الأصلي محدودة جداً وتنحصر في 3 ملفات فقط:
- `OpenReadEra/orebridge/include/StProtocol.h`
- `OpenReadEra/erapdf/erapdf/EraPdfBridge.h`
- `OpenReadEra/erapdf/erapdf/EraPdfBridge.cpp`

بينما توجد جميع الإضافات الجديدة للتعليقات وتشكيل العربية وبناء NDK داخل `core/reader-engine/src/main/cpp/`.

---

## التراخيص والاعتمادات

- **محرك OpenReadEra (`erapdf` / `orecrop` / MuPDF / FreeType / libjpeg-turbo / jbig2dec / OpenJPEG)**:
  مرخّص تحت **`GNU AGPL-3.0-or-later`** ويعمل كعملية مستقلة معزولة.
  المصدر الأصلي: https://readera.org/book-reader/OpenReadEra
- **خط IBM Plex Sans Arabic**:
  مرخّص تحت **`SIL Open Font License 1.1`**.
- **AndroidX, Jetpack Compose Material 3 Expressive, Room, DataStore, Hilt**:
  مرخّصة تحت **`Apache License 2.0`**.

> يرجى مراعاة متطلبات ترخيص **AGPL-3.0-or-later** عند إعادة توزيع المشروع أو التعديلات المبنية على `OpenReadEra`.

---

## ملاحظات حالية وخارطة الطريق

- [ ] استبدال مسار `ndkDir` الثابت في `core/reader-engine/build.gradle.kts` بقراءة تلقائية من `local.properties` / `ANDROID_NDK_HOME` / `android.ndkDirectory`.
- [ ] إضافة ملف `LICENSE` رسمي وتوقيع إصدارات GitHub Releases.
- [ ] إزالة تحذيرات الإهلاك الطفيفة (`hiltViewModel` من الحزمة الجديدة، `rememberTransformableState` مع `centroid`، و`rememberBottomSheetState`).
- [ ] إضافة اختبارات وحدة للـ C++ (`ArabicShaper.cpp`) و`LibraryViewModel` و`ReaderViewModel` و`RoomLibraryRepository.pruneMissingBooks()`.
- [ ] التحقق العملي من الحالات الحدية لـ BiDi في `FreeText` والملفات المدوّرة (`Rotate`) على جهاز فعلي.
- [ ] إضافة دعم `x86_64` كخيار بناء للتطوير على المحاكيات.
