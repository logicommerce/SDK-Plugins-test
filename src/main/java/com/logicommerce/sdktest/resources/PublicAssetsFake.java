package com.logicommerce.sdktest.resources;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import com.logicommerce.sdk.resources.PluginResourceException;
import com.logicommerce.sdk.resources.PublicAsset;
import com.logicommerce.sdk.resources.PublicAssets;

/**
 * <p>In-memory {@link PublicAssets} for plugin tests. Every operation is synchronized.</p>
 *
 * <p>Arguments are validated as the SDK documents, before the store is read and whatever the outcome:
 * {@link #store(String, byte[]) store} throws an {@link IllegalArgumentException} for a null or invalid name (one that
 * does not match {@link PublicAssets#NAME_PATTERN}), a null content, a content larger than
 * {@link PublicAssets#MAX_FILE_SIZE} or a content whose SHA-256 is not the one in its name;
 * {@link #find(Collection) find} throws it for a null collection, and never finds a null or invalid name. Storing a
 * name that is already stored leaves it as it was and returns it. {@link #nameOf(byte[], String)} builds the valid name
 * of a content, and {@link #nameOf(String, String)} the one of a text in UTF-8.</p>
 *
 * <p>The address of a file is the base address given to the constructor, the folder of its type and its name,
 * separated by {@code /}, as production lays files out under the address of the CDN: {@code js}, {@code css},
 * {@code fonts} for {@code woff2}, {@code images} for {@code webp}, {@code avif}, {@code png} and {@code jpg}, and
 * {@code animations} for {@code json} and {@code riv}.</p>
 *
 * <p>{@link #getStoreCalls()} lists the name of every successful {@link #store(String, byte[]) store}, also the ones
 * that found the file already stored, so a test can check which files a plugin uploads.</p>
 *
 * <p>{@link #failWith(PluginResourceException)} makes every operation throw the given
 * {@link PluginResourceException}, {@link #failWith(String, PluginResourceException)} every call of one method, and
 * {@link #failWith(String, PluginResourceException, int)} only the next calls of that method, which then succeed
 * again; counted failures are thrown first, and the same exception instance every time. Failures are thrown after the
 * arguments are validated and change nothing; {@link #clearFailures()} undoes them.</p>
 */
public class PublicAssetsFake implements PublicAssets {

	public static final String DEFAULT_BASE_URL = "https://assets.example.com/1/plugin/assets";

	private static final Pattern NAME = Pattern.compile(NAME_PATTERN);

	private static final Map<String, String> FOLDERS = Map.of("js", "js", "css", "css", "woff2", "fonts", "webp",
			"images", "avif", "images", "png", "images", "jpg", "images", "json", "animations", "riv", "animations");

	private final String baseUrl;

	private final Map<String, StoredFile> files;

	private final List<String> storeCalls;

	private final ResourceFailures failures;

	public PublicAssetsFake() {
		this(DEFAULT_BASE_URL);
	}

	public PublicAssetsFake(String baseUrl) {
		this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl");
		this.files = new LinkedHashMap<>();
		this.storeCalls = new ArrayList<>();
		this.failures = new ResourceFailures(PublicAssets.class);
	}

	public static String nameOf(byte[] content, String extension) {
		return HexFormat.of().formatHex(sha256(content)) + "." + extension;
	}

	public static String nameOf(String content, String extension) {
		return nameOf(content.getBytes(StandardCharsets.UTF_8), extension);
	}

	@Override
	public synchronized List<PublicAsset> find(Collection<String> names) throws PluginResourceException {
		if (names == null) {
			throw new IllegalArgumentException("names is null");
		}
		failures.check("find");
		List<PublicAsset> found = new ArrayList<>();
		for (String name : new LinkedHashSet<>(names)) {
			StoredFile file = name == null ? null : files.get(name);
			if (file != null) {
				found.add(file.asset);
			}
		}
		return found;
	}

	@Override
	public synchronized PublicAsset store(String name, byte[] content) throws PluginResourceException {
		requireName(name);
		requireContent(name, content);
		failures.check("store");
		storeCalls.add(name);
		StoredFile file = files.computeIfAbsent(name, key -> new StoredFile(toAsset(key, content), content.clone()));
		return file.asset;
	}

	public void failWith(PluginResourceException exception) {
		failures.failWith(exception);
	}

	public void failWith(String methodName, PluginResourceException exception) {
		failures.failWith(methodName, exception);
	}

	public void failWith(String methodName, PluginResourceException exception, int times) {
		failures.failWith(methodName, exception, times);
	}

	public void clearFailures() {
		failures.clear();
	}

	public synchronized boolean contains(String name) {
		return files.containsKey(name);
	}

	public synchronized byte[] getContent(String name) {
		StoredFile file = files.get(name);
		return file == null ? null : file.content.clone();
	}

	public synchronized List<String> getStoreCalls() {
		return List.copyOf(storeCalls);
	}

	public synchronized int size() {
		return files.size();
	}

	public synchronized void clear() {
		files.clear();
		storeCalls.clear();
	}

	private PublicAsset toAsset(String name, byte[] content) {
		return new PublicAsset(name, baseUrl + "/" + folderOf(name) + "/" + name, content.length);
	}

	private static String folderOf(String name) {
		return FOLDERS.get(name.substring(name.lastIndexOf('.') + 1));
	}

	private static void requireName(String name) {
		if (name == null || !NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("The name " + name + " does not match " + NAME_PATTERN);
		}
	}

	private static void requireContent(String name, byte[] content) {
		if (content == null) {
			throw new IllegalArgumentException("content is null");
		}
		if (content.length > MAX_FILE_SIZE) {
			throw new IllegalArgumentException("The file " + name + " is larger than " + MAX_FILE_SIZE + " bytes");
		}
		if (!name.equals(nameOf(content, name.substring(name.lastIndexOf('.') + 1)))) {
			throw new IllegalArgumentException("The SHA-256 of the content of " + name + " is not the one in its name");
		}
	}

	private static byte[] sha256(byte[] content) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(content);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static final class StoredFile {

		private final PublicAsset asset;

		private final byte[] content;

		private StoredFile(PublicAsset asset, byte[] content) {
			this.asset = asset;
			this.content = content;
		}
	}

}
