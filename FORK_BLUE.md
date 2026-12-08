# يوميرو الأزرق

هذا المستودع فورك مستقل من [Yumeiro](https://github.com/siamform/yumeiro) للاستخدام بجانب النسخة الرسمية على Android.

## عزل النسختين

- **Application ID:** `com.aimenalwaaby.yumeiro.blue`
- **اسم التطبيق:** `يوميرو الأزرق`
- **مصدر تحديثات التطبيق:** `aimenalwaaby-prog/yumeiro-blue` فقط.
- **المصدر الأصلي للكود:** `upstream` = `https://github.com/siamform/yumeiro.git`
- بيانات Android، وقواعد البيانات، وSharedPreferences، والملفات المؤقتة منفصلة تلقائيًا لأن Application ID مختلف.
- مخطط OAuth للفورك هو `yumeiroblue://` بدل `yumeiro://` حتى لا تتنافس النسختان على روابط تسجيل الدخول.
- لا يحتوي الفورك على شهادة توقيع المطور الأصلي. يجب توقيع إصداراته بمفتاح خاص بالفورك.

## مزامنة تحديثات المطور

```bash
git fetch upstream
git switch blue-main
git merge upstream/main
# حل التعارضات واختبر قبل النشر
git push origin blue-main
```

لا يتم تنزيل تحديثات `upstream` تلقائيًا إلى جهاز المستخدم. بعد مراجعة ودمج التعديلات وبناء APK ونشره في Releases الخاصة بالفورك، سيظهر إشعار التحديث داخل «يوميرو الأزرق» فقط.

## البناء محليًا خارج GitHub

المتطلبات: JDK 17 أو أحدث، Android SDK 37، وبيئة Gradle الموجودة في المستودع.

لإنشاء نسخة اختبار تثبت بجانب النسخة الرسمية:

```bash
./gradlew assembleMobileDebug
```

الناتج يكون في:

```text
app/build/outputs/apk/mobile/debug/app-mobile-debug.apk
```

لإصدار قابل للتحديث، أنشئ مفتاحًا خاصًا مرة واحدة واحفظه خارج Git أو في مكان آمن:

```bash
keytool -genkeypair -v -keystore "$HOME/.keys/yumeiro-blue-release.jks" \
  -alias yumeiro-blue -keyalg RSA -keysize 4096 -validity 10000
cp keystore.properties.example keystore.properties
```

ثم عدّل `keystore.properties` ليشير إلى المفتاح وكلمات المرور. لا تغيّر هذا المفتاح بعد نشر أول إصدار؛ Android لن يسمح بتثبيت تحديث موقّع بمفتاح مختلف فوق النسخة المثبتة.

```bash
MT_UPDATE_REPO_OWNER=aimenalwaaby-prog \
MT_UPDATE_REPO_NAME=yumeiro-blue \
./gradlew assembleMobileRelease
```

بما أن التوقيع مستقل، لا يمكن لنسخة «يوميرو الأزرق» استبدال النسخة الرسمية، ولا يمكن للنسخة الرسمية تحديثها أو استبدالها.

## فحص سريع قبل التسليم

```bash
./gradlew testMobileDebugUnitTest
./gradlew lintMobileDebug
./gradlew assembleMobileDebug
apkanalyzer manifest application-id app/build/outputs/apk/mobile/debug/app-mobile-debug.apk
```

يجب أن يظهر المعرّف `com.aimenalwaaby.yumeiro.blue`. الاختبار النهائي على جهاز Android حقيقي: ثبّت النسخة الرسمية ثم APK الفورك، اكتب إعدادًا مختلفًا في كل نسخة، ثم تحقق من بقاء الإعدادين منفصلين. بعد ذلك انشر إصدارًا أعلى للفورك فقط وتحقق من أن إشعار التحديث يظهر في الفورك دون ظهور أي تغيير في النسخة الرسمية.
