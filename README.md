# Orange PS1 🍊

Emulador de PlayStation 1 para Android con diseño Orange propio, de **zakponeck** (vargvikernes05@gmail.com).

**Descarga:** https://github.com/zakponeck/orange-ps1/releases/latest
**Página Orange:** https://zakponeck.github.io/orange-emuladores/

## Novedades v1.2.0 (diseño)
- Biblioteca rediseñada: tarjetas con carátula redondeada, carátula genérica con iniciales y color propio por juego, etiqueta de formato (CHD/BIN/ISO…), tamaño y tiempo jugado, botón ▶ circular y ★ de favorito.
- Menú lateral como cajón que se superpone (con fondo oscurecido) en vez de aplastar la lista; respeta la barra de estado y de navegación (Android 15).
- Medidas en dp: paddings y radios ya no se ven diminutos en pantallas de alta densidad.
- Controles en partida estilo DualShock: △ verde, ○ rojo, ✕ azul, □ rosa, gatillos y D-pad con formas propias.
- Compilación automática en GitHub Actions (cada PR).

## Qué trae
- Biblioteca con barra lateral compacta, búsqueda, favoritos, Continuar y tiempo jugado
- Importar juegos propios: ISO, BIN/CUE, CHD, PBP, IMG, M3U multidisco
- Importar tu BIOS propia (scph1001.bin, scph5501.bin…)
- Controles DualShock completos: △ ○ ✕ □, L1/L2/R1/R2, SELECT/START, sticks analógicos
- ↺ Reiniciar juego visible con confirmación (conserva memory card y estados)
- 10 estados, memory card, cambio de disco, velocidad 1x/2x/3x, captura PNG
- Mejora de resolución 2x (NEON), dithering, saltar frames, región, multitap
- Mando Bluetooth/USB, aviso de actualización encontrada
- Portadas online a pedido (libretro thumbnails) o desde archivo, por juego
- Trucos GameShark por juego, activar/desactivar en partida
- Filtros CRT suave/fuerte y scanlines, rebobinar ~10 s
- Captura PNG, GIF 5 s y MP4 10 s en Pictures/OrangePS1
- Ajustes por juego (2x, frameskip, sticks, controles, mando), estadísticas y logros locales
- Respaldo ZIP (estados, memory cards, portadas, trucos) y WebDAV propio; exportar/importar memory cards
- Multijugador WiFi 2-4: el anfitrión crea sala en el menú de partida, invitados se unen por IP en la misma WiFi y mandan sus controles
- Temas: Naranja, Morado, Azul, Verde, Rosa
- Android 7+ (API 24), universal arm64/ARM/x86_64/x86

## Límites honestos
- **Sin juegos ni BIOS incluidos.** Importa solo archivos que tengas derecho a usar.
- Sin BIOS funciona con HLE limitado: algunos juegos fallan; con tu BIOS va mejor.
- La mejora 2x puede bajar FPS en celulares modestos; por defecto va apagada.
- Multijugador es local por WiFi (pantalla JPEG del anfitrión), no servidor en internet; el invitado necesita la misma WiFi.
- MP4 sin audio; si el celular no soporta el codificador, avisa y no graba.

## Núcleo y licencia
Núcleo de emulación: **PCSX ReARMed** (proyecto libretro), licencia GPL-2.0.
Fuente: https://github.com/libretro/pcsx_rearmed — licencia en `app/src/main/assets/LICENSE-PCSX-ReARMed.txt`.
La interfaz Orange es código propio de zakponeck.

## Compilar
`./build.sh` (JDK 17, Android SDK 35, NDK r26) o desde GitHub → Actions → *Compilar Orange PS1* → Run workflow.
