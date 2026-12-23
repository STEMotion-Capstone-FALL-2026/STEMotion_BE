package com.stemotion.domain.ai.service;

import java.util.List;
import java.util.Set;

/**
 * The approved STEM icon names for ILLUSTRATED_EXPLAINER scenes.
 *
 * <p>Mirrors STEM_ICONS in STEMotion_FE/src/remotion/flat/stemIcons.ts, where
 * each name is bound to a Phosphor icon. The list is supplied in Gemini's
 * instructions; both AI responses and saved scenes validate names locally.
 */
public final class StemIconCatalog {

    private StemIconCatalog() {}

    public static final List<String> NAMES = List.of(
        "atom", "lightning", "magnet", "wave", "thermometer", "rocket", "planet", "sun", "moon",
        "star", "shooting-star", "gauge", "scales", "radioactive", "lightbulb", "plug", "solar-panel",
        "windmill", "waveform", "speaker", "compass", "flask", "test-tube", "eyedropper", "fire",
        "drop", "solution", "snowflake", "hexagon", "recycle", "dna", "virus", "bug", "microscope",
        "leaf", "plant", "tree", "flower", "heart", "heartbeat", "brain", "bone", "tooth",
        "eye", "ear", "pill", "syringe", "fish", "bird", "butterfly", "animal", "person", "grains",
        "vegetable", "globe", "cloud", "rain", "wind", "tornado", "hurricane", "mountains",
        "ocean", "math-operations", "function", "calculator", "ruler", "triangle", "circle",
        "square", "cube", "sphere", "cylinder", "infinity", "pi", "sigma", "percent", "chart-line",
        "chart-bar", "chart-pie", "plus-minus", "equals", "cpu", "code", "terminal", "database",
        "binary", "robot", "laptop", "tree-structure", "flow", "network", "lock", "key", "gear",
        "wrench", "hammer", "engine", "car", "airplane", "train", "factory", "battery", "clock",
        "hourglass", "question", "target", "trophy", "book", "student", "sparkle"
    );

    /** The Vietnamese names of {@link #NAMES}, in the same order, as the icon picker shows them. */
    private static final List<String> LABELS = List.of(
        "Nguyên tử", "Điện, tia sét", "Nam châm", "Sóng", "Nhiệt độ", "Tên lửa", "Hành tinh", "Mặt Trời",
        "Mặt Trăng", "Ngôi sao", "Sao băng", "Đồng hồ đo", "Cân bằng", "Phóng xạ", "Bóng đèn", "Ổ điện",
        "Pin mặt trời", "Cối xay gió", "Âm thanh", "Loa", "La bàn", "Bình thí nghiệm", "Ống nghiệm", "Ống nhỏ giọt",
        "Ngọn lửa", "Giọt nước", "Dung dịch", "Đông đặc", "Vòng, tinh thể", "Tuần hoàn", "ADN", "Virus", "Côn trùng",
        "Kính hiển vi", "Lá cây", "Cây non", "Cây", "Hoa", "Tim", "Nhịp tim", "Não", "Xương", "Răng", "Mắt", "Tai",
        "Thuốc", "Tiêm chủng", "Cá", "Chim", "Bướm", "Động vật", "Con người", "Ngũ cốc", "Rau củ", "Trái Đất", "Mây",
        "Mưa", "Gió", "Lốc xoáy", "Bão", "Núi", "Đại dương", "Phép tính", "Hàm số", "Máy tính bỏ túi", "Thước đo",
        "Tam giác", "Hình tròn", "Hình vuông", "Hình lập phương", "Hình cầu", "Hình trụ", "Vô cực", "Số Pi", "Tổng",
        "Phần trăm", "Đồ thị", "Biểu đồ cột", "Biểu đồ tròn", "Cộng trừ", "Bằng nhau", "Bộ vi xử lý", "Mã nguồn",
        "Dòng lệnh", "Cơ sở dữ liệu", "Nhị phân", "Robot", "Máy tính", "Cấu trúc cây", "Luồng xử lý", "Mạng lưới",
        "Bảo mật", "Khóa", "Bánh răng", "Cờ lê", "Búa", "Động cơ", "Ô tô", "Máy bay", "Tàu hỏa", "Nhà máy", "Pin",
        "Thời gian", "Đồng hồ cát", "Câu hỏi", "Mục tiêu", "Thành tích", "Sách", "Học sinh", "Điểm nhấn"
    );

    private static final Set<String> NAME_SET = Set.copyOf(NAMES);

    public static boolean isKnown(String name) {
        return name != null && NAME_SET.contains(name.trim().toLowerCase());
    }

    /** Vietnamese name of an icon; the text itself when the icon is unknown. */
    public static String label(String name) {
        int at = name == null ? -1 : NAMES.indexOf(name.trim().toLowerCase());
        return at < 0 ? name : LABELS.get(at);
    }

    /** The icon a person means by its Vietnamese or English name; null when there is none. */
    public static String byLabel(String typed) {
        String wanted = typed == null ? "" : typed.strip().replaceAll("\\s+", " ");
        for (int i = 0; i < NAMES.size(); i++) {
            if (NAMES.get(i).equalsIgnoreCase(wanted) || LABELS.get(i).equalsIgnoreCase(wanted)) return NAMES.get(i);
        }
        return null;
    }

    public static List<String> labels() {
        return LABELS;
    }
}
