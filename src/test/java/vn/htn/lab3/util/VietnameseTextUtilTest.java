package vn.htn.lab3.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VietnameseTextUtilTest {

    @Test
    void stripsVietnameseAccentsAndSpecialLetters() {
        assertThat(VietnameseTextUtil.toAscii("Khuyến mãi 50% cuối tuần!"))
                .isEqualTo("Khuyen mai 50% cuoi tuan!");
        assertThat(VietnameseTextUtil.toAscii("Đà Lạt — Nông sản sạch đường 3/2"))
                .isEqualTo("Da Lat - Nong san sach duong 3/2");
        assertThat(VietnameseTextUtil.toAscii("   ")).isEmpty();
        assertThat(VietnameseTextUtil.toAscii(null)).isEmpty();
    }
}
