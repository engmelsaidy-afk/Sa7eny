# صحّيني · Sa7eny

App to wake me up: منبه أندرويد مايقفش غير لما تحل لغز.

- منبهات بساعة محددة أو قبل الفجر بأي عدد دقايق، لأيام معينة أو كل يوم أو مرة واحدة.
- الفجر محسوب على الموبايل بطريقة الهيئة المصرية العامة للمساحة (١٩٫٥ درجة)، من غير إنترنت.
- ٣ أنواع ألغاز (حساب، ذاكرة، ترتيب أرقام) بـ ٣ مستويات، والنوع بيتغير كل مرة.
- رنة تانية بعد الحل بمدة تختارها، مرة واحدة وبلغز بسيط.
- أول دقيقة صوت هادي من الطبيعة، وبعدها النغمة تبدأ هادية وتعلى كل ٣٠ ثانية لحد أعلى صوت تختاره، حتى لو الموبايل صامت، بنغمات جاهزة أو من ملفاتك.
- وضع اختبار: جرّب الألغاز والرنة بالصوت اللي يريحك.
- عربي وإنجليزي، فاتح وغامق. أندرويد ٨ أو أحدث.

## التنزيل

من صفحة [Releases](../../releases/latest) نزّل `Sa7eny.apk` وافتحه على الموبايل.

## Development

Kotlin and Jetpack Compose. Every push runs `.github/workflows/build.yml`: unit tests, the APK, and a test that rings a real alarm on a locked emulator and solves the puzzle. A push to `main` publishes the APK as a release when `appVersion` in `gradle.properties` is new.

The `SIGNING_KEY` repository secret holds the signing keystore (base64 PKCS12). Without it the APK gets a temporary signature and will not install over an earlier version.

Font: [Alexandria](https://fonts.google.com/specimen/Alexandria), SIL Open Font License (`licenses/`). Nature sounds: `licenses/SOUNDS.md`. The alarm tones were generated for this app.
