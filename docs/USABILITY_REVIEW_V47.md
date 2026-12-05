# Shortcut 0.9.15 (47) — logic and usability review

## What changed

- **Discover and start:** the home screen gives first-time users direct
  entry points, prioritizes favorites and recently used tools without
  duplicates, and has short, specific guidance for all 39 catalog tools in
  Arabic and English. Search understands task phrases and returns to the
  previous group when dismissed. Automation templates and history have a
  visible back action.
- **Compose a scheduled task:** draft fields survive activity recreation.
  Returning from a permission screen after recreation does not silently
  save or duplicate the draft. The user can finish by tapping Save again.
- **Read the execution history:** an unmet condition is recorded as
  **Skipped**, not as a successful execution. A stop request no longer
  appears to finish the last step successfully or restart a wait. Completing
  a one-time run cannot overwrite a newer edit or resurrect a deleted entry.
  Invalid screenshot delays surface as input errors.
- **Understand notifications and permissions:** the app and channel must
  permit an actionable scheduled notification. Disabled notifications
  produce a remediation hint instead of a misleading prepared result.
  Android may still require you to tap a notification to open an external app.
- **Create, extract, and retrieve files:** QR/ZIP processing runs off the
  interface thread and shows progress. ZIP extraction reports usable files
  rather than an inaccessible path; results can be opened or shared. Android
  MediaStore outputs are published only after the writer closes successfully;
  partial outputs are cleared on failure.

## دليل سريع

- افتح **الرئيسية** للوصول إلى المسح وملفات PDF والترجمة، أو اكتب وصف المهمة في البحث.
- استخدم **الأدوات** لاستعراض الأقسام. للتنقل من نتيجة البحث إلى القسم السابق اضغط رجوع.
- لإنشاء موعد افتح **الأتمتة** واختر إنشاء مهمة. إن طلب الجهاز إذنًا وأعيد فتح الشاشة،
  راجع المسودة واضغط **حفظ** مجددًا.
- حالة **تم التخطي** تعني أن المهمة لم تُنفَّذ لأن شرطها لم يتحقق، وليست نجاحًا أو فشلًا.
- عند تعطيل الإشعارات راجع إعدادات إشعارات شورت كت وفئة المهام المجدولة داخل أندرويد.
- بعد إنشاء ملف أو فك الضغط، استخدم **فتح** أو **مشاركة** على بطاقة النتيجة.

## Verification and limits

Behavior tests cover routine outcomes and cancellation, immutable revision
checks, notification dispatch policy, file publication, safe ZIP cleanup,
and catalog/search behavior. Instrumented tests cover draft recreation,
navigation and a guided file operation; compilation alone is not a
real-device run. Background launch and system-provider behavior depend on
Android version, permissions and device settings. This is a debug-signed
Android build, not a Play production signature.
