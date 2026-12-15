<p align="center"><img src="icon512.png" width="128" alt="Mustamsakati icon"></p>

<h1 align="center">مستمسكاتي · Mustamsakati</h1>
<p align="center"><b>تذكير بانتهاء وثائقك ووثائق عائلتك، ويقرأ تاريخ الانتهاء من صورة الوثيقة دون إنترنت</b><br>
Document-expiry reminders for Iraqi families. Reads the expiry date from a photo, fully offline.</p>

---

## بالعربية

**مستمسكاتي** تطبيق أندرويد مجاني ومفتوح المصدر. يحفظ تواريخ انتهاء البطاقة الوطنية والجواز وإجازة السوق والسنوية وبطاقة السكن وغيرها، لك ولكل فرد من عائلتك، ويذكّرك قبل انتهائها.

### الميزات
- 📷 **قراءة تاريخ الانتهاء من صورة الوثيقة:**
  - في **الجواز والبطاقة الوطنية الموحدة** يقرأ الأسطر المقروءة آلياً (MRZ) ويتحقق منها بأرقام التحقق الدولية (ICAO 9303). يستخرج تاريخ الانتهاء ورقم الوثيقة ونوعها.
  - في **الوثائق الأخرى** يبحث عن التاريخ المكتوب بجانب «تاريخ النفاذ / الانتهاء / صالحة لغاية / Expiry».
  - القراءة تتم داخل الهاتف، والصورة تُحذف فوراً. والمستخدم يراجع النتيجة دائماً قبل الحفظ.
- 👨‍👩‍👧 **وثائق العائلة:** صاحب لكل وثيقة، مع تصفية حسب الشخص.
- 🔔 **تذكيرات مرنة:** قبل 6 أشهر، 3، شهرين، شهر، أسبوعين، أسبوع، 3 أيام، يوم، ويوم الانتهاء. وبعد الانتهاء تذكير شهري حتى التجديد.
- ✅ زر **«جدّدتها»** لإدخال التاريخ الجديد بخطوة واحدة.
- 🗓️ شاشة **«القادم»** مرتّبة حسب الأشهر، وإضافة الموعد إلى **التقويم**.
- 🏛️ زر **«إجراءات التجديد على بوابة أور»** يفتح [ur.gov.iq](https://ur.gov.iq) ليرى المستخدم الإجراءات من مصدرها الرسمي المحدَّث. التطبيق لا ينسخ محتوى البوابة.
- 💾 نسخ احتياطي واستعادة في ملف، ومظهر فاتح أو داكن، وأحجام خط، ومنع لقطات الشاشة.

### الخصوصية
- **بلا صلاحية إنترنت ولا كاميرا ولا وصول إلى الصور.** التصوير يتم عبر تطبيق الكاميرا نفسه.
- الصلاحيتان الوحيدتان: **الإشعارات**، و**التشغيل بعد إعادة تشغيل الهاتف** لإعادة ضبط موعد الفحص اليومي.
- البيانات داخل التطبيق فقط، ولا تدخل في النسخ الاحتياطي السحابي.

### حدود بصراحة
- قراءة الصور قد تخطئ مع الصور المائلة أو المعتمة. ولا يُقرأ **الأرقام الهندية (١٢٣)** جيداً، فأدخل التاريخ يدوياً في هذه الحالة.
- التذكير يعتمد على نظام الهاتف، وبعض أوضاع توفير البطارية قد تؤخره.

---

## English

Offline Android app that tracks expiry dates of Iraqi documents (national ID, passport, driving license, vehicle registration, residence card, visas, cards…) for the whole family and sends reminders.

**Photo scan:** on-device Tesseract (WASM, Arabic + English) in a sandboxed WebView, then:
1. **MRZ parsing** (TD1 ID cards, TD2, TD3 passports). The parser tolerates OCR confusions (`«`/`>` for `<`, O/0, I/1, S/5, B/8, inserted or dropped characters) and validates fields with ICAO 9303 check digits.
2. Otherwise, **keyword-anchored printed dates** (d/m/y, y/m/d, `15 MAR 2030`, Arabic month names, card `MM/YY`).

The photo is never stored. The user always confirms the result.

**Permissions:** `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`. No INTERNET, CAMERA or storage permission. Reminders use an inexact daily alarm (`setAndAllowWhileIdle`), with no exact-alarm permission.

### Testing
| Suite | Result |
|---|---|
| Core (date math 1990–2100 round-trip, reminder scheduling, Arabic wording, sorting) | 40/40 |
| DocScan text parsing (ICAO 9303 specimens TD1/TD3, noisy MRZ, Arabic/English printed dates) | 29/29 |
| Full OCR pipeline on 5 synthetic documents in headless Chrome | 4/5 read correctly (passport scan, skewed blurred passport photo, ID-card back MRZ, driving license). The registration printed in Arabic-Indic digits failed. |

The documents are synthetic, not real Iraqi documents. Real photos will vary. Version 1.0 has not yet been tested on a physical phone.

### Build
```bash
sudo apt install aapt dalvik-exchange zipalign apksigner android-sdk-platform-23 openjdk-17-jdk
./build.sh   # runs tests, builds and signs Mustamsakati.apk (needs keys/mst.keystore + keys/mst.pass)
```
minSdk 23, targetSdk 36. APK ≈ 7.8 MB (OCR models included). No Gradle.

### Third-party (in `assets/ocr`, licenses in `third_party/`)
tesseract.js and tesseract.js-core (Apache-2.0), Tesseract `ara`/`eng` traineddata (Apache-2.0), jsQR (Apache-2.0).

*Independent personal project; not affiliated with any government body. The Ur portal link opens the official site as-is.*

**Author:** Mustafa S. Aljumaily (م. مصطفى صادق الجميلي) · **License:** MIT
