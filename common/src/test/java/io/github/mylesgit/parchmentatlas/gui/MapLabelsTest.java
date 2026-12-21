package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which game languages switch map names to the game's own font. */
class MapLabelsTest {
	@Test
	void chineseJapaneseAndKoreanUseThePlainFont() {
		for (String code : new String[]{"zh_cn", "zh_tw", "zh_hk", "ja_jp", "ko_kr", "lzh"}) assertTrue(MapLabels.isCjk(code), code);
		for (String code : new String[]{"en_us", "de_de", "fr_fr", "ru_ru", "", "zha"}) assertFalse(MapLabels.isCjk(code), code);
		assertFalse(MapLabels.isCjk(null));
	}
}
