# blobatar (Kotlin Multiplatform)

Avatares deterministas: el mismo nombre da la misma figura en la web y en la app. Port a Kotlin
Multiplatform (Android e iOS, Compose) del núcleo de [blobatar](https://github.com/Alain00/blobatar)
2.7.0, licencia MIT (ver `LICENSE`).

```kotlin
BlobatarImage("Karla Núñez", size = 40.dp)          // Compose: Canvas, sin imágenes
Blobatar.figure("Karla Núñez").svg(96)               // el mismo SVG que la librería JS
```

- `Blobatar.figure(name)`: silueta, paleta y marcas (trazos y círculos) en un lienzo de 100×100.
- `BlobatarImage(name, size)`: la figura dibujada en Compose.
- El nombre se normaliza como en la web (NFC, `trim`, minúsculas).

Fuera de alcance: animación, expresiones y fondo (la web usa el estilo `blob` sin fondo).

Pruebas: `./gradlew :blobatar:testAndroidHostTest` (`BlobatarParityTest` compara contra SVG
generados con la librería original).
