# Đưa DinoEvo lên Google Play + bật AdMob

Phần code đã làm xong. Phần còn lại phải làm trên tài khoản của bạn, theo thứ tự dưới đây.

## 0. Đã làm sẵn

- Gắn AdMob: banner ở menu, quảng cáo toàn màn hình (tối đa 1 lần mỗi 3 lượt chơi và cách nhau ít nhất 90 giây, chỉ hiện khi bấm CHƠI LẠI hoặc MENU), và quảng cáo có thưởng "x2 DNA".
- Có form xin đồng ý (consent, chuẩn GDPR) cho người chơi ở châu Âu. Ở menu có mục "Quyền riêng tư & quảng cáo" để đổi lựa chọn.
- targetSdk 36 (Android 16), đáp ứng yêu cầu hiện tại của Google Play.
- GitHub tự build file **.aab** đã ký upload key. Tải ở mục Actions → lần build mới nhất → artifact `DinoEvo-aab`.
- Upload key nằm ở `D:\Projects\iOS-APP\PLAY-UPLOAD-KEY\` (ngoài repo). **Hãy sao lưu thư mục này** (USB hoặc Google Drive riêng tư). Mất khóa thì phải nhờ Google hỗ trợ đặt lại.
- Bản debug (.apk) **luôn dùng quảng cáo test**, nên bạn có thể bấm thử thoải mái.

## 1. Tạo tài khoản Google Play Console

1. Vào https://play.google.com/console và đóng phí 25 USD (trả 1 lần).
2. Tài khoản **cá nhân** mới phải chạy **thử nghiệm kín (closed testing) với ít nhất 12 người trong 14 ngày** thì mới được phát hành công khai. Hãy chuẩn bị trước 12 email Gmail.

## 2. Tạo app AdMob → lấy ID thật

1. Vào https://admob.google.com → Apps → Add app → Android → chọn "Chưa có trên store" → tên app: DinoEvo.
2. Copy **App ID**. Nó có dạng `ca-app-pub-XXXXXXXX~YYYYYYYY`.
3. Tạo 3 ad unit: **Banner**, **Interstitial**, **Rewarded** (phần thưởng: 1, tên tùy ý). Copy cả 3 ID, dạng `ca-app-pub-XXXX/ZZZZ`.
4. Gửi 4 ID đó cho Claude để gắn vào app. Nếu muốn tự làm: vào GitHub repo → Settings → Secrets and variables → Actions → tab **Variables** → tạo `ADMOB_APP_ID`, `ADMOB_BANNER_ID`, `ADMOB_INTERSTITIAL_ID`, `ADMOB_REWARDED_ID`.
5. AdMob → Privacy & messaging → **GDPR** → tạo message và publish. Nếu bỏ bước này, form xin đồng ý sẽ không hiện ở châu Âu.

## 3. Tạo app trên Play Console

- Tên: DinoEvo · Loại: **Game** · **Miễn phí** · package: `com.dinoevo.game` (**không đổi được** sau lần upload đầu).
- **Ký app (App signing)**: chọn "Use Google-generated key" (mặc định). Upload key của mình đã nằm trong file .aab.
- Store listing: dùng ảnh trong thư mục `store-listing/`:
  - Icon: `icon-512.png`
  - Feature graphic: `feature-graphic-1024x500.png`
  - Ảnh chụp màn hình: cần ít nhất 2 ảnh. Chụp từ điện thoại trong lúc chơi (màn hình ngang).
- Chính sách quyền riêng tư: https://github.com/dinhvancntt/appdev/blob/main/PRIVACY.md

## 4. Điền các mục trong "App content"

| Mục | Trả lời |
|---|---|
| Ads | **Yes, my app contains ads** |
| Target audience | **13+** (đừng chọn dưới 13, nếu không app phải theo chính sách Families) |
| Data safety | Có thu thập: **Device or other IDs** (Advertising ID) và **App activity / App interactions**. Mục đích: Advertising or marketing, Analytics. Mã hóa khi truyền: Yes. Người dùng không xóa được dữ liệu này qua app → No. Dữ liệu chia sẻ với Google AdMob. |
| Advertising ID | **Yes**, dùng cho Advertising |
| Content rating | Làm bảng câu hỏi IARC: game, không bạo lực/máu/cờ bạc → ra mức Everyone / 3+ |
| Government / News / Health… | No |

## 5. Upload

1. Testing → **Closed testing** → tạo track → thêm 12 email người thử.
2. Create release → upload `DinoEvo-vNN.aab` (tải từ GitHub Actions).
3. Gửi review. Sau 14 ngày, khi đủ 12 người thử, vào Production → Apply for production.

Mỗi lần cập nhật: push code lên → GitHub tự build file .aab mới với versionCode cao hơn → upload file đó.

## 6. app-ads.txt (nên làm, không bắt buộc)

AdMob cần file `app-ads.txt` nằm trên website của nhà phát triển. Website đó cũng là website bạn khai báo trong Play Console. Khi có website, Claude sẽ tạo file này cho bạn.
