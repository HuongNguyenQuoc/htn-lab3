package vn.htn.lab3.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VietnameseTextUtilTest {

    @Test
    void removesVietnameseAccents() {
        assertEquals("Nong san sach Da Lat", VietnameseTextUtil.toAscii("Nông sản sạch Đà Lạt"));
        assertEquals("Giam gia 20% cuoi tuan!", VietnameseTextUtil.toAscii("Giảm giá 20% cuối tuần!"));
        assertEquals("Mua 2 tang 1 hom nay", VietnameseTextUtil.toAscii("Mua 2 tặng 1 hôm nay"));
    }

    @Test
    void replacesSpecialCharactersAndExtraSpaces() {
        assertEquals("A - B \"C\"", VietnameseTextUtil.toAscii("A – B “C”"));
        assertEquals("x y", VietnameseTextUtil.toAscii("  x 😀  y "));
    }

    @Test
    void handlesNullAndEmpty() {
        assertEquals("", VietnameseTextUtil.toAscii(null));
        assertEquals("", VietnameseTextUtil.toAscii(""));
    }
}
