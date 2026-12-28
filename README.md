# BaanLink

แอป Android สื่อสารภายในครอบครัว (≤ 10 เครื่อง) สำหรับใช้งานได้ทั้งตอนมีอินเทอร์เน็ตและกรณีอินเทอร์เน็ตล่มทุกระบบ

## ฟีเจอร์หลัก (Release `v1.0.0`)
* **Ultra-Low-Power 2-Tier Radio:**
  * เปิดหน้าแอป: สแกนอัตโนมัติผ่าน Pure BLE (`SCAN_MODE_BALANCED`) + Google Nearby Connections เมื่อเปิด Wi-Fi + Nostr Public Relays เมื่อมีเน็ต
  * พับแอป / ปิดหน้าจอ: พัก GNC อัตโนมัติหลัง 60 วินาที สลับเป็น Hardware-Filtered BLE (`SCAN_MODE_LOW_POWER`) พร้อมรับ **Walkie-Talkie (ว.2)** และ **SOS** ทันที และ **พักการรับส่งรูปขนาดใหญ่จนกว่าจะเปิดแอป** เพื่อประหยัดแบตเตอรี่สูงสุด
* **Walkie-Talkie (ว.2) พูดสดแม้ปิดหน้าจอ:** ใช้ IMA-ADPCM 4:1 (~4 KB/s) + Event-driven `PARTIAL_WAKE_LOCK` + `AudioFocus` + `connectedDevice|mediaPlayback` Foreground Service
* **Direct Message & Group Chat:** ส่งข้อความ, รูปย่อ WebP, คลิปเสียง AAC และวิทยุ ว.2 ได้ทั้งเข้ากลุ่มครอบครัวหรือเฉพาะบุคคล
* **UX/UI เรียบง่ายสำหรับผู้สูงอายุ:** แบ่งเป็น 3 แถบใหญ่ชัดเจน (**แชท**, **วิทยุ ว.2**, **ฉุกเฉิน**) ตัวหนังสือใหญ่ ปุ่มกดตอบสนองแบบ Tactile 0.97 scale + Haptics + Tabular Numerals
* **E2EE + Offline QR + Self-APK Share:** เข้ารหัส AES-256-GCM ด้วย Family Key จาก QR Code และแชร์ไฟล์ APK ผ่าน Wi-Fi/Bluetooth โดยไม่พึ่งเน็ต
* **GitHub Releases Auto-Updater:** ตรวจสอบและดาวน์โหลด APK เวอร์ชันใหม่จาก `moo2120/BaanLink` Releases อัตโนมัติ

## Build
```bash
gradle testDebugUnitTest assembleDebug
```
