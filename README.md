# WebView Cookie & Google Sheets Helper (Android / Kotlin)

এটি একটি Android (Kotlin + Material 3 + ViewBinding) WebView অ্যাপ, যেখানে:
- নির্দিষ্ট HTTPS ওয়েবসাইট অ্যাপের ভেতরেই লোড হয় এবং বাইরের অ্যাপে রিডাইরেক্ট ব্লক থাকে।
- পেজ লোড হওয়ার পর `CookieManager` দিয়ে বর্তমান URL-এর কুকি ও সেশন/টোকেন পড়া যায় এবং আলাদা বাটনে ক্লিক করে ক্লিপবোর্ডে কপি করা যায়।
- ব্যবহারকারীর সাইন-ইন ও অনুমতির মাধ্যমে **Google Sheets API v4** ব্যবহার করে লিঙ্ক অনুযায়ী শিটের ভিউ (Read-only) বা এডিট (Read & Write) অ্যাক্সেস করা যায়।

## গুরুত্বপূর্ণ কারিগরি নোট

### ১. `shouldOverrideUrlLoading` মেথডে `return true` বনাম `return false`
আপনার নির্দেশনায় সব লিঙ্কে `return true` দেওয়ার কথা বলা হয়েছিল। কিন্তু Android `WebViewClient`-এ:
- **`return true`** দিলে WebView ধরে নেয় অ্যাপ নিজেই লিঙ্কটি হ্যান্ডেল করেছে, ফলে **পেজ লোড সম্পূর্ণ বন্ধ হয়ে যায়**।
- **`return false`** দিলে লিঙ্কটি **একই WebView-এর ভেতরেই** লোড হয় (বাইরের ব্রাউজার/অ্যাপে যায় না)।

তাই [MainActivity.kt](app/src/main/java/com/example/webviewhelper/MainActivity.kt)-এ সঠিক নিয়ম ব্যবহার করা হয়েছে:
- `https://` লিঙ্ক → `return false` (অ্যাপের ভেতরেই লোড হবে)
- `intent://`, `market://`, `fb://`, `instagram://`, `tel:`, `mailto:`, `http://` ইত্যাদি → `return true` (বাইরের অ্যাপে রিডাইরেক্ট ও অনিরাপদ HTTP ব্লক করা হবে)

### ২. Google Sheets API বনাম Google Drive API
- **Google Sheets API (`spreadsheets.readonly` / `spreadsheets`)**: ব্যবহারকারীর যে শিটে আগেই অ্যাক্সেস আছে, সেই শিটের সেল পড়া বা এডিট করার জন্য। (এই প্রজেক্টে এটি বাস্তবায়ন করা হয়েছে।)
- **Google Drive API (`permissions.create`)**: নতুন কোনো ইমেইল বা লিঙ্কে ভিউ/এডিট শেয়ারিং পারমিশন *প্রদান/পরিবর্তন* করার জন্য আলাদাভাবে Google Drive API ও স্কোপ প্রয়োজন।

## প্রজেক্ট স্ট্রাকচার
- [AndroidManifest.xml](app/src/main/AndroidManifest.xml) — `INTERNET`, `ACCESS_NETWORK_STATE`, `usesCleartextTraffic="false"`, `allowBackup="false"`
- [network_security_config.xml](app/src/main/res/xml/network_security_config.xml) — শুধু HTTPS অনুমোদিত
- [MainActivity.kt](app/src/main/java/com/example/webviewhelper/MainActivity.kt) — WebView কনফিগারেশন, লিঙ্ক নিয়ন্ত্রণ, কুকি ডায়ালগ, এবং Google Identity OAuth ফ্লো
- [CookieHelper.kt](app/src/main/java/com/example/webviewhelper/util/CookieHelper.kt) — `CookieManager` দিয়ে কুকি রিড, সেশন/টোকেন ফিল্টার, এবং নিরাপদ ক্লিপবোর্ড কপি (`EXTRA_IS_SENSITIVE`)
- [SheetsUrlParser.kt](app/src/main/java/com/example/webviewhelper/sheets/SheetsUrlParser.kt) — Google Sheet লিঙ্ক থেকে Spreadsheet ID এক্সট্র্যাক্টর
- [GoogleSheetsManager.kt](app/src/main/java/com/example/webviewhelper/sheets/GoogleSheetsManager.kt) — Google Sheets REST API v4 দিয়ে Read/Write

## চালানোর নিয়ম (Android Studio)
1. Android Studio খুলে **Open** নির্বাচন করুন এবং এই ফোল্ডারটি সিলেক্ট করুন।
2. Gradle sync সম্পন্ন হলে ডিফল্ট URL পরিবর্তন করতে [strings.xml](app/src/main/res/values/strings.xml)-এ `default_start_url` আপডেট করুন।
3. **Google Sheets API** চালু করার জন্য Google Cloud Console সেটআপ করুন:
   - একটি প্রজেক্ট তৈরি করে **Google Sheets API** Enable করুন।
   - **OAuth consent screen** কনফিগার করুন এবং প্রয়োজনীয় স্কোপ (`spreadsheets.readonly` ও `spreadsheets`) যুক্ত করুন।
   - **Credentials → Create Credentials → OAuth client ID → Android** নির্বাচন করে:
     - Package name: `com.example.webviewhelper`
     - SHA-1 certificate fingerprint (Android Studio Gradle `signingReport` থেকে পাওয়া যাবে) বসিয়ে Save করুন।
4. অ্যাপ রান করুন (Android 7.0 / API 24 বা তদূর্ধ্ব ডিভাইস/এমুলেটরে Google Play Services থাকা আবশ্যক)।

## নিরাপত্তা নোট
- কুকি ও সেশন টোকেন কখনোই স্বয়ংক্রিয়ভাবে Logcat-এ প্রিন্ট বা Google Sheets-এ আপলোড করা হয় না; ব্যবহারকারী আলাদা বাটনে ক্লিক করলেই কেবল ক্লিপবোর্ডে কপি হয়।
- Android 13+ ডিভাইসে কপি করা কুকির ক্ষেত্রে `ClipDescription.EXTRA_IS_SENSITIVE` চালু থাকে, যাতে ক্লিপবোর্ড প্রিভিউয়ে সংবেদনশীল মান না দেখায়।
- শিট আপডেটে `valueInputOption=RAW` ব্যবহার করা হয়েছে যাতে ভুলবশত ফর্মুলা ইনজেকশন না ঘটে।
- প্রয়োজন হলে নির্দিষ্ট সাইটের লগইনের জন্য `MainActivity.kt`-এ `setAcceptThirdPartyCookies(binding.webView, true)` করতে পারেন।
