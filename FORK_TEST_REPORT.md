# تقرير تحقق يوميرو الأزرق

## نتائج مؤكدة من الكود

- Application ID مضبوط على `com.aimenalwaaby.yumeiro.blue`.
- النسخة الرسمية تستخدم `dev.asfakul.yumeiro`، لذلك لا يمكن لـ Android اعتبارهما التطبيق نفسه.
- Android سيضع بيانات النسختين في sandbox مختلف، بما في ذلك preferences وقواعد البيانات والملفات.
- مصدر التحديث داخل التطبيق مضبوط افتراضيًا على `aimenalwaaby-prog/yumeiro-blue`، وليس `siamform/yumeiro`.
- روابط OAuth للفورك تستخدم `yumeiroblue://` لتجنب منافسة النسخة الرسمية.
- لا يتم تضمين شهادة توقيع النسخة الرسمية في الفورك؛ التوقيع المحلي يمر عبر `keystore.properties` ومفتاح خاص بالفورك.
- تم تشغيل `git diff --check` دون أخطاء، ودُفعت التغييرات إلى `blue-main`.

## فحص البناء

المحاولة الأولى كشفت أن البيئة تفتقد `javac`. تم تثبيت `openjdk-21-jdk-headless`، ثم كشفت المحاولة التالية أن Android SDK غير موجود في هذه البيئة (`SDK location not found`). لذلك لم يتم إنشاء APK هنا، ولم يتم الادعاء بنجاح البناء.

## ما يجب تنفيذه على جهاز البناء المحلي

```bash
./gradlew testMobileDebugUnitTest
./gradlew assembleMobileDebug
apkanalyzer manifest application-id app/build/outputs/apk/mobile/debug/app-mobile-debug.apk
```

يجب أن تكون النتيجة `com.aimenalwaaby.yumeiro.blue`.

## اختبار Android الإلزامي

لا تتوفر في بيئة التنفيذ الحالية نسخة Android رسمية مثبتة أو جهاز Android يمكن التحكم به. بعد بناء APK محليًا، يجب:

1. تثبيت Yumeiro الرسمي ثم APK يوميرو الأزرق دون حذف الرسمي.
2. تشغيل التطبيقين وكتابة إعدادات مختلفة في كل نسخة.
3. التحقق من عدم ظهور إعدادات النسخة الأولى في الثانية.
4. نشر إصدار أعلى في Releases الخاصة بـ `aimenalwaaby-prog/yumeiro-blue` فقط.
5. التحقق من ظهور إشعار التحديث في الأزرق فقط، ثم التحقق من عدم تغير الرسمي.
6. الاحتفاظ بمفتاح توقيع الفورك نفسه لكل إصدار لاحق.
