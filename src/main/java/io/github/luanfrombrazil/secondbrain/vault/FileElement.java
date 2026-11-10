package io.github.luanfrombrazil.secondbrain.vault;

/**
 * A file shown in the graph, linked to a card: a PDF, an image, anything.
 *
 * @param path   relative to the vault when the file was moved into it; absolute when only the path is kept
 * @param moved  whether the file lives inside the vault
 */
public record FileElement(String id, String name, String path, boolean moved) {
}
