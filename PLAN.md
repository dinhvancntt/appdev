# DinoEvo: kế hoạch app

Game chạy vô tận kiểu khủng long, ghép 3 ý tưởng:
- **#3 Tiến hóa (roguelite):** game chính.
- **#4 Thử thách hằng ngày:** kéo người chơi quay lại mỗi ngày và tạo lượt chia sẻ.
- **#1 Dynamic Island:** dành cho giai đoạn 2.

> Tên "DinoEvo" và hình pixel chỉ là tạm. **Không dùng chữ "Chrome", "Google" hay sprite khủng long gốc của Chrome**, nếu không App Store có thể từ chối theo guideline 4.1 (Copycats).

---

## 1. Đã làm trong bản MVP (code có sẵn trong thư mục này)

| Tính năng | Chi tiết | File |
|---|---|---|
| Chạy vô tận | Tốc độ tăng dần từ 380 lên 900 pt/s. Có xương rồng (đứng một mình hoặc theo nhóm 1–3 cây) và chim bay ở 3 độ cao | `Game/GameScene.swift` |
| Điều khiển | Chạm **nửa phải** để nhảy, **giữ nửa trái** để cúi (khi đang bay thì rơi nhanh). Có rung phản hồi (haptic) | `GameScene.swift` |
| 5 loài khủng long | Rex (cơ bản), Raptor (nhảy đôi), Trike (húc đổ xương rồng, hồi chiêu 6 giây), Ankylo (thêm 1 mạng), Ptero (lượn) | `Model/Species.swift` |
| DNA | Mỗi viên DNA nhặt được = 3 DNA. Cứ 50m = 1 DNA. Dùng DNA để mở khóa loài mới | `RunModels.swift`, `GameStore.swift` |
| Thử thách hằng ngày | Cùng một map cho mọi người (seed lấy theo ngày UTC), mỗi ngày 3 lượt, chỉ dùng Rex để công bằng. Chia sẻ kết quả dạng emoji như Wordle | `Model/DailyChallenge.swift` |
| Lưu tiến trình | Lưu DNA, loài đã mở, kỷ lục và lượt chơi hằng ngày vào UserDefaults (dạng JSON) | `Model/GameStore.swift` |
| Màn hình | Menu chính, Tiến hóa (thẻ từng loài), Chơi game và bảng kết quả (chơi lại / chia sẻ / về menu) | `UI/` |
| Hình ảnh | Pixel art vẽ bằng ký tự ASCII trong code, chưa cần file ảnh. Thay bằng hình thật sau | `Game/Sprites.swift` |
| Unit test | Kiểm tra RNG có lặp lại đúng không, seed hằng ngày, giới hạn 3 lượt, mở khóa và lưu dữ liệu | `DinoEvoTests/` |

**Kỹ thuật:** SwiftUI cho menu, SpriteKit cho game, iOS 17+, chỉ iPhone, màn hình ngang. Không dùng thư viện ngoài.

**Vì sao map hằng ngày công bằng:** vị trí chướng ngại chỉ do `SeededRandom` quyết định, tính theo quãng đường đã chạy chứ không theo tốc độ khung hình. Các hiệu ứng trang trí (mây, sỏi, mảnh vỡ) dùng bộ random riêng nên không làm lệch map.

## 2. Cách build

Project dùng **XcodeGen**: file `.xcodeproj` được sinh ra từ `project.yml` nên không cần commit vào git.

**Có máy Mac:**
```bash
brew install xcodegen
cd DinoEvo
xcodegen generate
open DinoEvo.xcodeproj   # chọn simulator iPhone → Run (⌘R), test (⌘U)
```
Nhớ đổi `PRODUCT_BUNDLE_IDENTIFIER` trong `project.yml` và chọn Team trong Signing để chạy trên máy thật.

**Chỉ có Windows:** đưa thư mục `DinoEvo/` lên GitHub (thư mục này là gốc của repo). Workflow `.github/workflows/ios.yml` sẽ tự build và chạy test trên máy macOS của GitHub. Để cài lên iPhone hoặc lên TestFlight thì vẫn cần Mac, hoặc dịch vụ CI có ký app (Xcode Cloud, Codemagic).

## 3. Lộ trình

### Giai đoạn 1: hoàn thiện MVP (1–2 tuần)
- [ ] Chạy thử trên máy thật, chỉnh cảm giác chơi (trọng lực, khoảng cách chướng ngại, hitbox)
- [ ] Vẽ hình thật (thuê họa sĩ pixel hoặc dùng asset pack có license thương mại) và làm icon app
- [ ] Âm thanh: nhảy, nhặt DNA, va chạm, nhạc nền, kèm nút tắt âm
- [ ] Nút tạm dừng, tự tạm dừng khi app chạy nền
- [ ] Màn hướng dẫn lần đầu chơi

### Giai đoạn 2: giữ chân người chơi và tận dụng tính năng iOS (2–3 tuần)
- [ ] **Game Center:** bảng xếp hạng cho Thử thách hằng ngày và kỷ lục vô tận
- [ ] **Dynamic Island / Live Activity:** hiện chuỗi ngày chơi và nhắc "Thử thách #N đã có". Bản mini-game trên Island cần làm dạng theo lượt vì Live Activity bị giới hạn tần suất cập nhật
- [ ] **Widget màn hình khóa:** kỷ lục, số lượt hôm nay còn lại, chuỗi ngày chơi
- [ ] Thông báo nhắc thử thách mới mỗi sáng (cho người dùng tự bật/tắt)
- [ ] Chuỗi ngày chơi liên tiếp, có thưởng DNA
- [ ] Các vùng đất theo kỷ: Jura, Kỷ Băng Hà, Núi lửa. Mỗi vùng có chướng ngại riêng (thiên thạch, băng trượt)

### Giai đoạn 3: kiếm tiền
- [ ] Gói **xóa quảng cáo / Supporter** trả 1 lần (StoreKit 2)
- [ ] Skin cho từng loài (chỉ thay hình, không mạnh hơn)
- [ ] Quảng cáo có thưởng: xem quảng cáo để nhân đôi DNA cuối lượt. **Không** bán thêm lượt cho Thử thách hằng ngày để giữ công bằng
- [ ] Battle Pass theo mùa (nếu có đủ người chơi)

## 4. Chỉ số cần theo dõi
- Tỷ lệ quay lại sau 1 ngày (D1) và sau 7 ngày (D7). Mục tiêu D1 trên 35% với game casual
- Tỷ lệ người chơi Thử thách hằng ngày và số lượt bấm chia sẻ
- Số lượt chạy trung bình mỗi phiên và thời gian đến lần mở khóa loài đầu tiên (nên dưới 15 phút)

## 5. Thông số cân bằng (dễ chỉnh)
Tất cả nằm trong `GameScene.Tune`:
`gravity 2450`, `jumpVelocity 740` (nhảy cao khoảng 110pt, bay khoảng 0.6 giây), `startSpeed 380`, `maxSpeed 900`, `accelPerPoint 0.012`, chim bắt đầu xuất hiện sau 250m, hồi chiêu húc 6 giây, bất tử 1.5 giây sau khi mất giáp.
Giá mở khóa: Raptor 150, Trike 300, Ankylo 500, Ptero 800 DNA (`Species.cost`).
