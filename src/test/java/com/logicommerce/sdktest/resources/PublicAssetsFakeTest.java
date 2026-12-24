package com.logicommerce.sdktest.resources;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.logicommerce.sdk.resources.PluginResourceException;
import com.logicommerce.sdk.resources.PublicAsset;
import com.logicommerce.sdk.resources.PublicAssets;

class PublicAssetsFakeTest {

	private static final byte[] FONT = { 0x77, 0x4F, 0x46, 0x32, (byte) 0xFF, 0x00 };
	private static final String FONT_NAME = PublicAssetsFake.nameOf(FONT, "woff2");
	private static final String SHEET = "@layer document,brand;";
	private static final String SHEET_NAME = PublicAssetsFake.nameOf(SHEET, "css");
	private static final String SCRIPT_NAME = PublicAssetsFake.nameOf("export {};", "js");

	private final PublicAssetsFake assets = new PublicAssetsFake();

	@Test
	void testNameOfIsTheSha256InHexadecimalAndTheExtension() {
		assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855.css",
			PublicAssetsFake.nameOf(new byte[0], "css"));
		assertTrue(FONT_NAME.matches(PublicAssets.NAME_PATTERN));
	}

	@Test
	void testStoreKeepsTheBytesAndGivesTheAddressInTheFolderOfItsType() throws PluginResourceException {
		PublicAsset font = assets.store(FONT_NAME, FONT);
		PublicAsset sheet = assets.store(SHEET_NAME, SHEET.getBytes(StandardCharsets.UTF_8));

		assertEquals(new PublicAsset(FONT_NAME, PublicAssetsFake.DEFAULT_BASE_URL + "/fonts/" + FONT_NAME, FONT.length), font);
		assertEquals(PublicAssetsFake.DEFAULT_BASE_URL + "/css/" + SHEET_NAME, sheet.url());
		assertArrayEquals(FONT, assets.getContent(FONT_NAME));
		assertEquals(2, assets.size());
	}

	@Test
	void testTheAddressStartsWithTheGivenBaseUrl() throws PluginResourceException {
		PublicAssetsFake withBase = new PublicAssetsFake("https://assets.logicommerce.cloud/1/abc/assets");

		PublicAsset script = withBase.store(SCRIPT_NAME, "export {};".getBytes(StandardCharsets.UTF_8));

		assertEquals("https://assets.logicommerce.cloud/1/abc/assets/js/" + SCRIPT_NAME, script.url());
	}

	@Test
	void testStoringAStoredFileLeavesItAsItWasAndCountsTheCall() throws PluginResourceException {
		PublicAsset first = assets.store(FONT_NAME, FONT);
		PublicAsset second = assets.store(FONT_NAME, FONT.clone());

		assertSame(first, second);
		assertEquals(1, assets.size());
		assertEquals(List.of(FONT_NAME, FONT_NAME), assets.getStoreCalls());
	}

	@Test
	void testFindReturnsTheStoredFilesAmongTheNamesOnceEach() throws PluginResourceException {
		assets.store(FONT_NAME, FONT);
		assets.store(SHEET_NAME, SHEET.getBytes(StandardCharsets.UTF_8));

		List<PublicAsset> found = assets.find(Arrays.asList(SHEET_NAME, SCRIPT_NAME, "not-a-name.css", null, SHEET_NAME));

		assertEquals(1, found.size());
		assertEquals(SHEET_NAME, found.get(0).name());
	}

	@Test
	void testStoreKeepsEveryExtensionOfTheContract() throws PluginResourceException {
		String[][] folders = { { "js", "js" }, { "css", "css" }, { "woff2", "fonts" }, { "webp", "images" },
				{ "avif", "images" }, { "png", "images" }, { "jpg", "images" }, { "json", "animations" },
				{ "riv", "animations" } };
		for (String[] folder : folders) {
			byte[] content = folder[0].getBytes(StandardCharsets.UTF_8);
			String name = PublicAssetsFake.nameOf(content, folder[0]);

			assertEquals(PublicAssetsFake.DEFAULT_BASE_URL + "/" + folder[1] + "/" + name, assets.store(name, content).url());
		}
		assertEquals(9, assets.size());
	}

	@Test
	void testStoreRejectsInvalidArgumentsWithoutStoring() {
		byte[] tooLarge = new byte[PublicAssets.MAX_FILE_SIZE + 1];
		String tooLargeName = PublicAssetsFake.nameOf(tooLarge, "js");
		String textName = PublicAssetsFake.nameOf("text", "txt");

		assertThrows(IllegalArgumentException.class, () -> assets.store(null, FONT));
		assertThrows(IllegalArgumentException.class, () -> assets.store(textName, "text".getBytes(StandardCharsets.UTF_8)));
		assertThrows(IllegalArgumentException.class, () -> assets.store(FONT_NAME, null));
		assertThrows(IllegalArgumentException.class, () -> assets.store(tooLargeName, tooLarge));
		assertThrows(IllegalArgumentException.class, () -> assets.store(SHEET_NAME, FONT));
		assertThrows(IllegalArgumentException.class, () -> assets.find(null));
		assertEquals(0, assets.size());
		assertTrue(assets.getStoreCalls().isEmpty());
	}

	@Test
	void testFailuresChangeNothingAndCanBeCounted() throws PluginResourceException {
		PluginResourceException failure = new PluginResourceException("The storage is not available");
		assets.failWith("store", failure, 1);

		PluginResourceException thrown = assertThrows(PluginResourceException.class, () -> assets.store(FONT_NAME, FONT));
		assertSame(failure, thrown);
		assertFalse(assets.contains(FONT_NAME));

		assets.store(FONT_NAME, FONT);
		assertTrue(assets.contains(FONT_NAME));

		assets.failWith(failure);
		assertThrows(PluginResourceException.class, () -> assets.find(List.of(FONT_NAME)));
		assets.clearFailures();
		assertEquals(1, assets.find(List.of(FONT_NAME)).size());
	}

	@Test
	void testFailingAnUnknownMethodIsRejected() {
		PluginResourceException failure = new PluginResourceException("The storage is not available");

		assertThrows(IllegalArgumentException.class, () -> assets.failWith("delete", failure));
	}

}
