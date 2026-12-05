# Cài DinoEvo lên iPhone (chỉ có Windows, Apple ID miễn phí)

## Bước 1: Đưa code lên GitHub (làm 1 lần)
1. Tạo repo mới trên https://github.com/new, ví dụ tên `dinoevo`. Để **Private** cũng được.
2. Mở PowerShell trong thư mục `D:\Projects\iOS-APP\DinoEvo` rồi chạy:
   ```powershell
   # chỉ cần làm 1 lần trên máy này
   git config --global user.name "Tên của bạn"
   git config --global user.email "email-github-cua-ban@example.com"

   git init -b main
   git add .
   git commit -m "DinoEvo MVP"
   git remote add origin https://github.com/<tên-bạn>/dinoevo.git
   git push -u origin main
   ```
   Lần đầu push, Windows sẽ mở cửa sổ đăng nhập GitHub.

## Bước 2: Tải file .ipa
1. Vào repo trên GitHub, chọn tab **Actions**, bấm vào lần chạy mới nhất (mất khoảng 5–10 phút).
2. Kéo xuống mục **Artifacts** và tải `DinoEvo-ipa`. Đó là file zip, giải nén ra được `DinoEvo-unsigned.ipa`.
3. Nếu job `build` báo đỏ, tức là code lỗi biên dịch. Copy phần log lỗi gửi cho Claude để sửa.
4. Muốn build lại mà không sửa code: vào **Actions → iOS build & test → Run workflow**.

## Bước 3: Cài bằng Sideloadly
1. Cài **iTunes** bản tải trực tiếp từ apple.com (không lấy bản Microsoft Store) và **Sideloadly** từ https://sideloadly.io
2. Cắm iPhone vào máy tính bằng cáp. Trên iPhone, bấm **Tin cậy máy tính này**.
3. Mở Sideloadly, kéo file `DinoEvo-unsigned.ipa` vào, nhập Apple ID rồi bấm **Start**.
   - Bundle id mặc định `com.example.dinoevo` có thể bị Apple từ chối. Nếu báo lỗi, vào **Advanced options** và đổi thành tên riêng, ví dụ `com.tenban.dinoevo`.
4. Trên iPhone:
   - **Cài đặt → Quyền riêng tư & Bảo mật → Chế độ nhà phát triển**: bật lên, máy sẽ khởi động lại.
   - **Cài đặt → Cài đặt chung → Quản lý VPN & Thiết bị**: chọn Apple ID của bạn và bấm **Tin cậy**.
5. Mở DinoEvo và chơi 🦖

## Lưu ý
- App **hết hạn sau 7 ngày**. Hết hạn thì cài lại theo bước 3 (dữ liệu chơi vẫn giữ nếu không xóa app). Sideloadly có chế độ tự ký lại khi iPhone và máy tính dùng chung Wi-Fi.
- Apple ID miễn phí chỉ cài được tối đa 3 app tự ký cùng lúc.
- Mỗi lần sửa code: push lên GitHub, tải `.ipa` mới rồi cài đè.
