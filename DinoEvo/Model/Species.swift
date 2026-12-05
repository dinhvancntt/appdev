import UIKit

enum Ability: String, Codable {
    case basic, doubleJump, smash, armor, glide

    var title: String {
        switch self {
        case .basic: return "Cơ bản"
        case .doubleJump: return "Nhảy đôi"
        case .smash: return "Húc đổ"
        case .armor: return "Giáp"
        case .glide: return "Lượn"
        }
    }
}

enum Species: String, CaseIterable, Codable, Identifiable {
    case rex, raptor, trike, ankylo, ptero

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .rex: return "Rex"
        case .raptor: return "Raptor"
        case .trike: return "Trike"
        case .ankylo: return "Ankylo"
        case .ptero: return "Ptero"
        }
    }

    /// DNA needed to unlock.
    var cost: Int {
        switch self {
        case .rex: return 0
        case .raptor: return 150
        case .trike: return 300
        case .ankylo: return 500
        case .ptero: return 800
        }
    }

    var ability: Ability {
        switch self {
        case .rex: return .basic
        case .raptor: return .doubleJump
        case .trike: return .smash
        case .ankylo: return .armor
        case .ptero: return .glide
        }
    }

    var abilityDescription: String {
        switch self {
        case .rex: return "Khủng long khởi đầu. Không có kỹ năng, dùng cho Thử thách hằng ngày."
        case .raptor: return "Chạm bên phải lần nữa khi đang bay để nhảy thêm lần hai."
        case .trike: return "Va vào xương rồng sẽ húc đổ nó. Hồi chiêu 6 giây."
        case .ankylo: return "Có thêm 1 mạng mỗi lượt chạy."
        case .ptero: return "Giữ bên phải khi đang rơi để lượn chậm xuống."
        }
    }

    var bodyColor: UIColor {
        switch self {
        case .rex: return UIColor(red: 0.33, green: 0.55, blue: 0.36, alpha: 1)
        case .raptor: return UIColor(red: 0.30, green: 0.45, blue: 0.70, alpha: 1)
        case .trike: return UIColor(red: 0.62, green: 0.42, blue: 0.30, alpha: 1)
        case .ankylo: return UIColor(red: 0.45, green: 0.45, blue: 0.40, alpha: 1)
        case .ptero: return UIColor(red: 0.58, green: 0.35, blue: 0.58, alpha: 1)
        }
    }

    var bellyColor: UIColor {
        switch self {
        case .rex: return UIColor(red: 0.62, green: 0.80, blue: 0.55, alpha: 1)
        case .raptor: return UIColor(red: 0.62, green: 0.75, blue: 0.92, alpha: 1)
        case .trike: return UIColor(red: 0.90, green: 0.72, blue: 0.55, alpha: 1)
        case .ankylo: return UIColor(red: 0.75, green: 0.73, blue: 0.62, alpha: 1)
        case .ptero: return UIColor(red: 0.88, green: 0.68, blue: 0.85, alpha: 1)
        }
    }
}
