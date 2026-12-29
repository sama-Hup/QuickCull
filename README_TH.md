# QuickCull Android (Native Kotlin)

แอพ Android แนวนอนสำหรับเบราส์โฟลเดอร์รูปภาพและคัดลบรูปความเร็วสูง (รองรับการลบไฟล์จริงออกจากโฟลเดอร์ผ่าน Storage Access Framework ไม่ต้องรูท)

## วิธีสร้างไฟล์ `.apk` (เลือกทำวิธีใดวิธีหนึ่ง)

### วิธีที่ 1: สร้าง `.apk` อัตโนมัติผ่าน GitHub (ไม่ต้องลง Android Studio)
1. แตกไฟล์ ZIP นี้แล้วอัปโหลดทั้งหมดขึ้น Repository ใหม่บน [GitHub](https://github.com/new)
2. เปิดแท็บ **Actions** บน GitHub แล้วกดรัน workflow ชื่อ **Build QuickCull APK**
3. รอประมาณ 2 นาที แล้วดาวน์โหลดไฟล์ **QuickCull-debug-apk** (`app-debug.apk`) มาติดตั้งลงมือถือ Android ได้เลย

### วิธีที่ 2: สร้างผ่าน Android Studio บนคอมพิวเตอร์
1. แตกไฟล์ ZIP แล้วเปิดโฟลเดอร์ `QuickCull_Android` ด้วย **Android Studio**
2. รอ Gradle Sync เสร็จ แล้วกดเมนู **Build > Build Bundle(s) / APK(s) > Build APK(s)**
3. นำไฟล์ `app/build/outputs/apk/debug/app-debug.apk` ไปติดตั้งบนมือถือได้เลย
