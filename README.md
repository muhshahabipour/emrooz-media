# دانلود روز 0.4.7 — player review

برنامهٔ شخصی برای Android TV و اندرویدباکس با Android 8.0 به بالا. رابط فهرست، جستجو، جزئیات و حساب داخل اپ است و از صفحات واقعی سرویس داده می‌گیرد. هیچ فیلم نمونه، حساب ازپیش‌واردشده یا نتیجهٔ ساختگی در برنامه نیست.

پس از نصب، از دکمهٔ ورود وارد حساب خود شوید. ورود مرورگر این گفتگو به تلویزیون منتقل نشده است. احراز هویت در مسیر رسمی سرویس انجام می‌شود و پس از تشخیص ورود به رابط اپ برمی‌گردد. پلیر رسمی دارای مجوز سایت در صفحه‌ای جدا با کنترل‌های ریموت استفاده می‌شود. صفحهٔ اصلی وب جایگزین رابط اپ نشده است.

## قابلیت‌های متصل

- فهرست فیلم/سریال و صفحه‌بندی، جستجو و فرم فیلتر پیشرفته با گزینه‌های سرور.
- جزئیات، وضعیت علاقه‌مندی/لیست تماشا/دیده‌شده، فصل و قسمت، کیفیت، پخش و فایل‌های دانلود/صدا/زیرنویس موجود در پاسخ سرویس.
- صفحات حساب، اشتراک، پشتیبانی، نظرات، ایمیل، رمز و آواتار از طریق فرم‌ها و پیوندهای واقعی؛ هیچ ثبت موفقی بدون پاسخ سرور نمایش داده نمی‌شود.
- فرم‌های معمول، فایل تا۱۰مگابایت، نمایش نظرات و رأی با بازخوانی سرور. پرداخت خارجی نیازمند تأیید کاربر و برنامهٔ سازگار برای بازکردن مسیر رسمی است.
- دانلود واقعی در Downloads/ROOZ TV با وضعیت و لغو در اپ؛ اطلاعات ورود در هر تغییر مسیر فقط برای همان مقصد خوانده می‌شود.
- فونت محلی Vazirmatn، آیکن و بنر منتخب، حرکت با ریموت و تاریخچهٔ بازگشت.

## وضعیت بررسی

آزمون‌های داده و اتصال با داده‌های ساختگیِ مخصوص آزمون اجرا شده‌اند؛ این داده‌ها در APK قرار نمی‌گیرند. ساختار صفحات واقعی و آغاز پخش در مرورگر به‌صورت خواندنی بررسی شده است. هیچ لیست، نظر، رمز یا اطلاعات حساب زنده برای آزمون تغییر نکرده است.

این نسخه روی Mi Box یا شبیه‌ساز نصب و آزمایش نشده و برابری کامل تمام رفتارهای وب تأیید نشده است. ارسال فرم‌های واقعی حساب، خرید، دانلود طولانی و کنترل‌های پلیر باید روی دستگاه بررسی شوند. پاسخ‌های سایت با تغییر قالب می‌توانند نیازمند اصلاح پارسر باشند. کنترل‌هایی که فقط به جاوااسکریپت محاسباتی اختصاصی سایت وابسته‌اند و پیوند/فرم قابل‌استخراج ندارند، خودکار اجرا نمی‌شوند؛ داده یا عملیات حدس زده نمی‌شود. دانلود بعد از مرگ فرایند ازسرگرفته نمی‌شود. Android System WebView سازگار و دسترسی دستگاه به سرویس لازم است.

## Source and build

No credentials, session cookies, signed live media addresses or private signing keys are included. App ID `com.personal.rozplaytv`, versionCode19 (0.4.7-review), minSdk26, target35. Test JSON JAR is JVM-only; Android supplies org.json. jsoup1.24.1 and its license, Vazirmatn OFL and Lucide license are included. Bundled Lucide has two small compatibility edits (guarded parent access and ES2017-compatible flattening) for older TV WebViews.

With Android SDK platform35, Build Tools35.0.0 and JDK17+:

```sh
python3 build_local.py --platform /sdk/platforms/android-35 --tools /sdk/build-tools/35.0.0 --keystore /private/existing-personal.keystore
python3 verify_local.py
node --check app/src/main/assets/ui.js
```

A JRE-only host may pass `--ecj /path/to/ecj.jar` to both Python scripts. The existing personal test key uses alias `personal-tv`; this build script expects its personal-test password. Keep the key private. The script refuses to generate a new identity. For a separate independently signed build, adapt the signer configuration to your own existing key; such a build will not update this APK. The supplied release uses the prior APK's signer.

`app/src/main/assets` contains only UI, fonts, icons and branding. Fixtures/review documents remain outside APK. `docs/contract.md` describes the bridge; `review` records static review/test evidence and device validation limits.

## اصلاحات۰.۳.۱

مقیاس تلویزیونی روی بوم۱۲۸۰ تنظیم و عناصر جمع‌وجورتر شدند. عنوان، لینک و عکس هر کارت با نشانی همان اثر تطبیق داده می‌شوند؛ پوستر عمودی و بنر افقی مستقل‌اند. تأیید با ریموت فقط یک‌بار فعال می‌شود و تکرار نگه‌داشتن کلید انتخاب دوباره ایجاد نمی‌کند. بوک‌مارک‌ها تب فیلم/سریال، سه لیست واقعی، عملیات روی هر کارت و جستجوی پیشرفته مطابق انتخاب فعال دارند. پلیر کنترل بومی آیکنی، فوکوس لیمویی، زمان و نوار جابه‌جایی واقعی و پنجره‌های انتخاب هماهنگ با ظاهر اپ دارد.

آزمون‌های محلی و بازبینی کد انجام شده‌اند؛ اندازهٔ نهایی و تعامل پلیر روی تلویزیون فیزیکی هنوز بررسی نشده است.

## اصلاحات۰.۳.۲

صفحهٔ خانه شامل کاروسل با بنر تمام‌عرض، فلش‌های مستقل در دو طرف، نشانگرهای مرکزی و شمارندهٔ اسلاید است. فیلم‌های برگزیده، مشاهدات اخیر پخش و سریال‌های به‌روز از بخش‌های واقعی سایت نمایش داده می‌شوند. آخرین عنوان‌ها لیستی است: پوستر راست، اطلاعات و خلاصهٔ موجود، دکمهٔ جزئیات چپ. ترتیب فهرست مستقل از کاروسل حفظ می‌شود. صفحه‌بندی از لینک‌های واقعی سرور با وضعیت صفحهٔ فعال و قبلی/بعدی غیرفعال استخراج می‌شود. سایدبار راست با دسترسی‌های قبلی حفظ شده است. هیچ محتوای نمونه یا نوار پیشرفت ساختگی در APK نیست.

بررسی: ۱۱۶ assertion پارسر،۳۰ سیاست،۲۳ اتصال و۳۶ آزمون UI؛ نتیجهٔ نهایی در review/home-032.md ثبت می‌شود. تست روی Mi Box فیزیکی انجام نشده است.

## اصلاحات۰.۳.۳
بخش دانلود و پخش مطابق ساختار واقعی سایت ردیفی و بازشونده شد؛ عنوان نسخه، زبان، مدت، حجم و انکودر در سربرگ قرار دارند و عملیات در یک ردیف زیر آن نمایش داده می‌شوند. سربرگ با ریموت قابل انتخاب است. شناسهٔ هر فایل/پخش دقیقاً حفظ می‌شود. نمونهٔ کیفیت ثابتِ همان نسخه داخل اپ باز می‌شود و صفحهٔ سایر زیرنویس‌ها با پیوند سایت باز می‌شود؛ این صفحه به‌عنوان فایل زیرنویس دانلود نمی‌شود. فیلترهای اضافهٔ کیفیت و زبان حذف شدند و انتخاب فصل سریال باقی است. اطلاعات نسخه فقط از دادهٔ واقعی سایت می‌آید. پیش‌نمایش گفتگو دارای داده‌های نمونه است و داخل APK نیست.

## اصلاحات۰.۳.۴
سه گزارش کاربر اصلاح شدند: وضعیت حساب از نشانه‌های معتبر ورود/خروج پاسخ سایت می‌آید و دکمهٔ حساب/خروج یا ورود متناسب عوض می‌شود؛ صفحهٔ نامشخص وضعیت تأییدشده را حفظ می‌کند و بازنمایی محلی صفحهٔ قدیمی نشست منقضی را احیا نمی‌کند. صفحهٔ خانه فقط هدر اصلی و سایدبار دارد؛ اطلاعات مدت، امتیاز، ژانر، کشور، کارگردان، بازیگران و خلاصهٔ موجود کنار پوستر نشان داده می‌شوند. «بیشتر» با پیکان یکسان و لینک واقعی نمایش داده می‌شود؛ مشاهدات اخیر از تصویر همان عنوان استفاده می‌کند و پیشرفت ساختگی ندارد.

کنترل‌های بومی پلیر با اسکریپت محلی قابل‌آزمون به نمونهٔ واقعی JW متصل‌اند. آمادگی، قابلیت‌های موجود و نتیجهٔ فرمان بررسی می‌شوند؛ خطاها بی‌صدا پنهان نمی‌شوند. فوکوس WebView مسدود و انتخاب ریموت یک‌بار روی دکمهٔ بومی اجرا می‌شود. عقب/جلو رفتن نسبی از تغییر موقعیت مطلق جدا شده است. زیرنویس، صدا و کیفیت فقط در صورت ارائهٔ واقعی پلیر فعال می‌شوند. پلیر دارای RoozNative یا پل دسترسی به حساب نیست و پخش مجاز سایت حفظ شده است.

بررسی محلی:۱۲۸ assertion پارسر،۳۵ سیاست،۲۴ اتصال،۴۲ UI و۵ آزمون فرمان پلیر؛ کامپایل و امضای APK. تست فیزیکی Mi Box/Android TV انجام نشده است.

## اصلاحات۰.۳.۵ — بازبینی دوباره
خروج از حساب حتی اگر کاربر در زمان انتظار صفحه را عوض کند، وضعیت حساب را بازخوانی می‌کند. پخش/مکث در حالت بافرکردن فرمان مکث می‌فرستد. کنترل‌های سایت فقط پس از آماده‌شدن فرمان‌های پایه و دریافت موفق زمان/مدت مخفی می‌شوند. فوکوس اولیهٔ پیش‌فرض پس از آماده‌شدن از بازگشت به پخش منتقل می‌شود؛ حرکت آگاهانهٔ کاربر و فوکوس منو حفظ می‌شود. مکث صریحِ پیش از آماده‌شدن با پخش خودکار خنثی نمی‌شود.

تست‌های بازتولید هر ایراد ابتدا ناموفق و پس از اصلاح موفق بودند. آزمون وضعیت شروع پلیر مستقل از اندروید است و رفتار فوکوس اولیه، حفظ انتخاب کاربر و اولویت مکث را بررسی می‌کند. تست دستگاه واقعی انجام نشده است.

## اصلاحات۰.۳.۶ — کنترل‌های پلیر و موس
پخش/مکث بزرگ‌تر در مرکز و عقب/جلو کنار آن قرار دارند. بازگشت، زیرنویس و تنظیمات تنها دکمه‌های کناری‌اند؛ صدا، کیفیت، سرعت و تازه‌سازی در تنظیمات هستند. فوکوس چپ/راست ترتیب ثابت دارد و گزینه‌های غیرفعال را رد می‌کند؛ بالا به نوار زمان می‌رود. موس/ایرموس با حرکت نشانگر کنترل‌ها را نمایان می‌کند، دکمه‌ها حالت hover و نشانگر کلیک دارند، نوار زمان با کلیک/کشیدن کار می‌کند. نخستین کلیک روی ویدیو با کنترل‌های پنهان فقط آن‌ها را نمایان می‌کند؛ کلیک بعدی روی پس‌زمینه از همان فرمان بومی پخش/مکث استفاده می‌کند و به JW دوباره ارسال نمی‌شود. کشیدن یا لغو حرکت کلیک پخش محسوب نمی‌شود. ریموت معمولی همچنان پشتیبانی می‌شود؛ اپ ریموت بدون حسگر را به ایرموس تبدیل نمی‌کند.

ورودی فیزیکی موس/ریموت و ظاهر بومی روی Mi Box تست نشده‌اند. تصویر گفتگو طرح پیشنهادی با محتوای نمونه است؛ تصویر یا دادهٔ نمونه در APK قرار ندارد.

## Player review 0.4.7

Native player icons are generated from the bundled Lucide vectors via `node tools/generate_player_icons.cjs` during the APK build. Icon geometry, centering of icon/text groups, primary ring, right-side spacing, and selected-source header were aligned with the reviewed player layout. No account session or static preview image is bundled. Device rendering remains unverified. Node.js is required for generation and local UI checks.

## Application icon audit 0.4.7

Navigation, catalog, metadata, account, watchlist and source actions use bundled Lucide bindings. The virtual cursor, native selected-menu marker and download notification now use generated Lucide vectors too. Launcher and brand artwork retain the selected custom logo. Pointer hotspot remains aligned to the visible tip.

## Player startup compatibility 0.4.7

Removed unconditional API-29 ProgressBar height setters from the native player constructor. The 4px timeline rail now uses API-23 layer sizing inside its original 44px hit target. The build checks compiled player-chrome method references against the official SDK API history and rejects unsupported APIs for minSdk26. The compatibility regression was reproduced against the previous compiled APK classes. A physical-device crash trace was not available.

## Player button visibility 0.4.7

Removed the TextView custom onDraw override used for control content. Each button now inflates a centered standard ImageView and TextView, with explicit caption color and the same Lucide drawables. The parent FrameLayout retains focus, pointer input, command handling, dimensions and backgrounds; transport labels remain accessibility descriptions. Native drawing on MiBox needs device confirmation.

## Metadata and upward scrolling 0.4.7

Metadata values are separated by Persian commas at the original DOM entry boundaries, preserving multiword names. Cursor-mode wheel events above the content pane are routed from the fixed header to the page; wheels inside content and nested navigation remain browser-owned. Ordinary mouse mode is unchanged. Regression fixtures cover actor/genre/country lists, top-edge upward scrolling and the native button layout.

## Explicit cursor choice and genre captions 0.4.7

Virtual cursor is enabled by default. Its new persisted choice is written only by an explicit on-screen toggle; legacy Back/Menu changes do not migrate as an explicit choice. Back navigates or dismisses dialogs while preserving cursor mode, and hardware Menu no longer toggles it. Native confirmation dialogs bind the pointer during their own lifetime. Genre caption extraction now shares metadata formatting, and empty spl separators survive even for non-anchor values.

## Login and return flow 0.4.7

Official sign-in remains in an isolated WebView without a native JavaScript bridge. Native chrome shows loading, the official form, bounded callback verification, and retry/cancel states. An unverified landing page no longer causes an automatic login redirect loop. Only a positive session indicator completes authentication. Cancellation returns without changing the current view or pretending login succeeded. Successful login refreshes the originating page with its scroll and selected season, or restores the account menu; a protected-route login continues to the originally requested route. The native API compatibility gate now includes the authentication UI. Credential fields and cookies are not exposed to the renderer. Live login and callback behavior still require device validation.

## Player cursor visibility and hints 0.4.7

Player auto-hide hides both controls and the virtual pointer overlay without changing the persisted input mode. Remote movement reveals both again. The first OK gesture while hidden only reveals controls; it cannot also toggle playback. Pointer footer instructions, mode-change instructional toasts and visible reading-mode hints were removed. Actual operation/error messages and accessibility labels remain.

## انتشار به‌روزرسانی اجباری از GitHub

برای فعال‌کردن بررسی به‌روزرسانی، هنگام ساخت مقدار `--github-repo OWNER/REPO`
یا متغیر محیطی `ROOZ_GITHUB_REPO` را با نام مخزن عمومی وارد کنید.
برنامه هنگام باز شدن آخرین نسخهٔ پایدار GitHub Releases را بررسی می‌کند.
مثلاً برای نسخهٔ ۰.۵.۷، تگ `v0.5.7` داشته باشید و فایل
`Download-Rooz-0.5.7.apk` را به‌صورت مستقیم به Release اضافه کنید.
`VERSION_NAME` باید با تگ مطابقت داشته باشد و `VERSION_CODE` باید از نسخهٔ قبلی
بیشتر باشد. APK باید با همان کلید نسخه‌های قبلی امضا شود.
اسکریپت ساخت رمز Keystore را موقع امضا می‌پرسد. برای ساخت خودکار از
`ROOZ_KEYSTORE_PASSWORD` و، اگر رمز کلید متفاوت است، از `ROOZ_KEY_PASSWORD`
استفاده کنید.

پس از دانلود نسخهٔ جدید، برنامه نسخه، نام بسته، امضا و سازگاری با نسخهٔ
اندروید دستگاه را بررسی می‌کند و نصب را الزامی می‌کند. نصب با تأیید کاربر
در نصب‌کنندهٔ اندروید انجام می‌شود. وقتی GitHub در دسترس نیست یا نسخهٔ
قابل‌نصب پیدا نمی‌شود، برنامه به کار ادامه می‌دهد.

## فعال‌سازی تلویزیون و قفل برنامه

خروجی `Download-Rooz-0.5.7-enrollment.apk` را روی تلویزیون نصب کنید و
کد ۳۲ کاراکتری نمایش داده‌شده را برای سازنده بفرستید. این خروجی تنها
صفحهٔ دریافت کد را باز می‌کند. سپس APK ساخته‌شده با گزینهٔ
`--allowed-device` و همان کد را **روی همان نصب قبلی و بدون حذف برنامه یا
پاک‌کردن داده‌ها** نصب کنید. کلید دستگاه با Android Keystore نگهداری می‌شود.
بعد از پاک‌شدن کلید، باید با کد جدید دوباره نسخهٔ فعال‌شده بسازید.

در اولین ورود یک PIN شش تا دوازده رقمی تعیین کنید. پس از خروج از برنامه یا
رفتن به پس‌زمینه، ورود دوباره PIN می‌خواهد. بعد از چند PIN اشتباه، تلاش‌های
بعدی با فاصله انجام می‌شوند. پنجره‌های برنامه از اسکرین‌شات و ضبط صفحه با
امکانات معمول اندروید محافظت می‌شوند.

برای ساخت نسخهٔ متصل به GitHub، `--github-repo` و `--allowed-device` را
با هم وارد کنید. فقط APK سازگار با دستگاه که با همان کلید قبلی امضا شده
به‌عنوان به‌روزرسانی اجباری پیشنهاد می‌شود. برای نسخه‌های بعدی کد نسخه را
افزایش دهید و همان شناسهٔ مجاز را در زمان ساخت وارد کنید.
