# Orange PS1 🍊

Emulador de PlayStation 1 para Android con diseño Orange propio, de **zakponeck** (vargvikernes05@gmail.com).

**Descarga:** https://github.com/zakponeck/orange-ps1/releases/latest
**Página Orange:** https://zakponeck.github.io/orange-emuladores/

## Qué trae
- Biblioteca con barra lateral compacta, búsqueda, favoritos, Continuar y tiempo jugado
- Importar juegos propios: ISO, BIN/CUE, CHD, PBP, IMG, M3U multidisco
- Importar tu BIOS propia (scph1001.bin, scph5501.bin…)
- Controles DualShock completos: △ ○ ✕ □, L1/L2/R1/R2, SELECT/START, sticks analógicos
- ↺ Reiniciar juego visible con confirmación (conserva memory card y estados)
- 10 estados, memory card, cambio de disco, velocidad 1x/2x/3x, captura PNG
- Mejora de resolución 2x (NEON), dithering, saltar frames, región, multitap
- Mando Bluetooth/USB, aviso de actualización encontrada
- Android 7+ (API 24), universal arm64/ARM/x86_64/x86

## Límites honestos
- **Sin juegos ni BIOS incluidos.** Importa solo archivos que tengas derecho a usar.
- Sin BIOS funciona con HLE limitado: algunos juegos fallan; con tu BIOS va mejor.
- La mejora 2x puede bajar FPS en celulares modestos; por defecto va apagada.

## Núcleo y licencia
Núcleo de emulación: **PCSX ReARMed** (proyecto libretro), licencia GPL-2.0.
Fuente: https://github.com/libretro/pcsx_rearmed — licencia en `app/src/main/assets/LICENSE-PCSX-ReARMed.txt`.
La interfaz Orange es código propio de zakponeck.

## Compilar
`./build.sh` (JDK 17, Android SDK 35, NDK r26) o desde GitHub → Actions → *Compilar Orange PS1* → Run workflow.
