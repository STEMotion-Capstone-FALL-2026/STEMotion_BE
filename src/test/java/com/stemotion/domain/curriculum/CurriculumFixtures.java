package com.stemotion.domain.curriculum;

import com.fasterxml.jackson.databind.ObjectMapper;

/** The real catalogue (it is read-only) and a few codes tests create projects with. */
public final class CurriculumFixtures {
    private CurriculumFixtures() {}

    public static final CurriculumCatalog CATALOG = new CurriculumCatalog(new ObjectMapper());
    /** KHTN 8: "Lấy được ví dụ về hiện tượng dẫn nhiệt, đối lưu, bức xạ nhiệt …" */
    public static final String HEAT_8 = "KHTN8.49.8";
    /** Khoa học 4: "Sử dụng được nhiệt kế …" */
    public static final String SCIENCE_4 = "KH4.11.1";
    /** Toán 12, nguyên hàm – tích phân. */
    public static final String MATH_12 = "TOAN12.107.1";
    public static final String INFORMATICS_10 = "TIN10.43.4";
}
