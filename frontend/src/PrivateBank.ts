import { ApiError } from "./api";

// El recurso público contiene IV, datos comprimidos cifrados y etiqueta de autenticación.
// La clave es aleatoria de 256 bits y solo se usa en este navegador.
function decode(text: string) {
  return Uint8Array.from(atob(text), (c) => c.charCodeAt(0));
}

export async function unlockFirstBlock(file: File): Promise<string> {
  if (!globalThis.crypto?.subtle || typeof DecompressionStream === "undefined")
    throw new ApiError(
      400,
      "Abrí la academia en un navegador actualizado desde localhost o HTTPS.",
    );
  if (file.size > 128)
    throw new ApiError(400, "Elegí el archivo de clave privada del bloque 1.");
  const text = (await file.text()).trim();
  if (!/^[A-Za-z0-9_-]{43}$/.test(text))
    throw new ApiError(
      400,
      "Usá el archivo de clave privada que recibiste para el bloque 1.",
    );
  const response = await fetch("/banco-1.enc", {
    cache: "no-store",
    credentials: "omit",
  });
  if (!response.ok)
    throw new ApiError(
      404,
      "No se encontró el banco cifrado en esta versión de la aplicación.",
    );
  const raw = decode(text.replaceAll("-", "+").replaceAll("_", "/") + "=");
  try {
    const key = await crypto.subtle.importKey("raw", raw, "AES-GCM", false, [
      "decrypt",
    ]);
    const payload = decode(await response.text());
    const compressed = await crypto.subtle.decrypt(
      { name: "AES-GCM", iv: payload.subarray(0, 12), tagLength: 128 },
      key,
      payload.subarray(12),
    );
    const stream = new Blob([compressed])
      .stream()
      .pipeThrough(new DecompressionStream("gzip"));
    return await new Response(stream).text();
  } catch {
    throw new ApiError(
      400,
      "La clave no corresponde al bloque 1 o el banco cifrado está dañado.",
    );
  } finally {
    raw.fill(0);
  }
}
