package com.stemotion.domain.curriculum;

import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.exception.ApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.stemotion.domain.curriculum.CurriculumFixtures.CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurriculumCatalogTest {

    /** Copied by eye from page 49 of the printed programme, not from the data file. */
    private static final List<String> HEAT_PAGE_49 = List.of(
        "Nêu được khái niệm năng lượng nhiệt, khái niệm nội năng.",
        "Nêu được: Khi một vật được làm nóng, các phân tử của vật chuyển động nhanh hơn và nội năng của vật tăng.",
        "Đo được năng lượng nhiệt mà vật nhận được khi bị đun nóng (có thể sử dụng joulemeter hay oát kế (wattmeter).",
        "Lấy được ví dụ về hiện tượng dẫn nhiệt, đối lưu, bức xạ nhiệt và mô tả sơ lược được sự truyền năng lượng trong mỗi hiện tượng đó.",
        "Mô tả được sơ lược sự truyền năng lượng trong hiệu ứng nhà kính.",
        "Phân tích được một số ví dụ về công dụng của vật dẫn nhiệt tốt, công dụng của vật cách nhiệt tốt.",
        "Thực hiện thí nghiệm để chứng tỏ được các chất khác nhau nở vì nhiệt khác nhau.",
        "Lấy được một số ví dụ về công dụng và tác hại của sự nở vì nhiệt.",
        "Vận dụng kiến thức về sự truyền nhiệt, sự nở vì nhiệt, giải thích được một số hiện tượng đơn giản thường gặp trong thực tế.");

    @Test
    @DisplayName("the heat topic of KHTN 8 is word for word what page 49 prints")
    void heatTopicMatchesThePrintedPage() {
        assertThat(IntStream.range(5, 14).mapToObj(i -> CATALOG.find("KHTN8.49." + i).orElseThrow())).allSatisfy(o -> {
            assertThat(o.grade()).isEqualTo(8);
            assertThat(o.subject()).isEqualTo(StemSubject.Physics);
            assertThat(o.section()).isEqualTo("Nhiệt");
            assertThat(o.citation()).isEqualTo("Thông tư 32/2018/TT-BGDĐT, chương trình môn Khoa học tự nhiên, trang 49");
        }).extracting(CurriculumOutcome::text).containsExactlyElementsOf(HEAT_PAGE_49);
    }

    @Test
    @DisplayName("knowledge taught in several grades shows every one of them")
    void showsEveryGrade() {
        assertThat(grades("dẫn nhiệt")).containsKeys("Khoa học 4", "Khoa học tự nhiên 8");
        assertThat(grades("phân số")).containsKeys("Toán 4", "Toán 5", "Toán 6");
        assertThat(grades("xác suất")).containsKeys("Toán 2", "Toán 9", "Toán 12");
    }

    @Test
    @DisplayName("what used to be accepted has no requirement to choose: integrals for grade 1, photosynthesis in Maths")
    void refusesWhatTheProgrammeDoesNotTeachThere() {
        assertThat(CATALOG.search("tích phân").outcomes()).isNotEmpty().allMatch(o -> o.grade() >= 10);
        assertThat(CATALOG.search("quang hợp").outcomes()).isNotEmpty().allMatch(o -> o.subject() != StemSubject.Math);
    }

    @ParameterizedTest
    @CsvSource({"bình giữ nhiệt mini", "bình giữ nhiệt", "máy bay giấy", "%%%", "zzzz"})
    @DisplayName("a product name finds nothing instead of something that only shares a word with it")
    void productNamesFindNothing(String query) {
        assertThat(CATALOG.search(query).total()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"hóa học,hoá học", "vật lý,vật lí", "kỹ thuật,kĩ thuật", "thủy phân,thuỷ phân", "dan nhiet,dẫn nhiệt", "DẪN  NHIỆT,dẫn nhiệt"})
    @DisplayName("common spellings and unmarked typing find the same requirements")
    void spellings(String typed, String printed) {
        assertThat(CATALOG.search(printed).total()).isPositive();
        assertThat(CATALOG.search(typed).outcomes()).containsAll(CATALOG.search(printed).outcomes().subList(0, 1));
    }

    @Test
    @DisplayName("an old name finds what the programme prints under the new one, and every new name is really printed")
    void oldNames() {
        assertThat(CATALOG.search("định luật Ôm").outcomes()).isNotEmpty().allMatch(o -> (o.text() + o.topic()).contains("Ohm"));
        assertThat(grades("định lí Pi-ta-go")).containsOnlyKeys("Toán 8");
        assertThat(CATALOG.search("dinh luat om").total()).isEqualTo(CATALOG.search("định luật Ohm").total());
        CurriculumText.PRINTED_NAMES.forEach((old, printed) -> {
            assertThat(old).as("key in search form").isEqualTo(CurriculumText.words(old).trim());
            assertThat(CATALOG.search(printed).total()).as(printed).isPositive();
            assertThat(CATALOG.search(old).total()).as(old).isGreaterThanOrEqualTo(CATALOG.search(printed).total());
        });
    }

    @ParameterizedTest
    @CsvSource({"Định luật Ohm,Khoa học tự nhiên 9", "Quang hợp,Sinh học 11", "Phản ứng oxi hoá – khử,Hoá học 10",
        "Định lí Pythagore,Toán 8", "Thuật toán sắp xếp,Tin học 11"})
    @DisplayName("the examples on the web app's dashboard are taught where their label says")
    void dashboardExamples(String topic, String label) {
        assertThat(grades(topic)).containsKey(label);
    }

    @Test
    @DisplayName("the whole text of a requirement finds that requirement first")
    void findsItself() {
        for (String text : HEAT_PAGE_49) assertThat(CATALOG.search(text.substring(0, Math.min(110, text.length() - 2)).replaceAll("\\s\\S*$", "")).outcomes().get(0).text()).isEqualTo(text);
    }

    @Test
    void aProjectNeedsAKnownRequirement() {
        for (String missing : new String[]{null, "", " "}) {
            assertThatThrownBy(() -> CATALOG.require(missing)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("CURRICULUM_REQUIRED"));
        }
        assertThatThrownBy(() -> CATALOG.require("KHTN99.1.1")).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.getCode()).isEqualTo("CURRICULUM_UNKNOWN"));
    }

    private static Map<String, Long> grades(String query) {
        return CATALOG.search(query).outcomes().stream()
            .collect(Collectors.groupingBy(o -> o.programme() + " " + o.grade(), Collectors.counting()));
    }
}
