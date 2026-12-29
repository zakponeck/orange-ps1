# Orange PS1 🍊

Emulador de PlayStation 1 para Android con diseño Orange propio, de **zakponeck** (vargvikernes05@gmail.com).

**Descarga:** https://github.com/zakponeck/orange-ps1/releases/latest
**Página Orange:** https://zakponeck.github.io/orange-emuladores/

## v1.13.3 (pulido honesto)
- **Versión real, ya no escrita a mano:** ℹ️ Créditos y 🔄 Buscar
  actualización leen la versión del paquete instalado (antes quedaba
  vieja en cada pulido y el aviso podía mentir).
- **ℹ️ Créditos** trae ✨ novedades, 🧪 qué probar en el realme C75
  (Pac-Man BIN+CUE multitrack sin copiar, Reiniciar, Equilibrado vs
  720p suave con FPS/únicos, Liberar espacio) y ⚠️ límites honestos:
  PCSX ReARMed máximo **2x NEON**, 720p/1080p suave = presentación
  bilineal (no render nativo, no PGXP/Vulkan tipo DuckStation), 60 FPS
  no prometido en todos los juegos, BIN/IMG suelto sin hoja de pistas
  puede perder música CD y **.ccd no se enlaza como CUE** (para música
  completa: BIN+CUE juntos o CHD; no se añadió conversor ni soporte CCD).
- Sin cambios de núcleo (PCSX ReARMed exacto de v1.13.2), perfiles,
  controles, memory cards ni estados. Misma firma: instala encima.
  Sin juegos ni BIOS. Compilado no es probado: falta prueba en el C75.

## v1.13.2
- **Pulido:** diálogos con diseño Orange propio (morado/naranja, ya no el cuadro negro de sistema), insets de barras del sistema en biblioteca y partida (las barras se reocultan al volver el foco), franjas de deslizar que ya no tapan ☰/R2 ni botones, y puerta anti doble toque al jugar/importar/añadir sin copiar (no se abren dos partidas ni dos selectores).
- **↺ Reiniciar juego:** cancelar con atrás o tocando fuera ahora reanuda la partida (antes quedaba en pausa hasta reabrir el menú).
- **🧹 Liberar espacio completo:** además del temporal ZIP borra el temporal CUE multitrack, media y respaldos ZIP en cache, con conteo de lo liberado. BIN+CUE multitrack sigue en sitio sin duplicar; no se añadió conversor CHD.
- **Arreglos:** la comprobación de actualización comparaba contra v1.6.0 y siempre avisaba de una «nueva» versión; portadas online con tope de 8 MB y tamaño acotado; importar copiando con tope 2 GB y limpieza del `.part` si falla; índices de ajustes acotados; captura/MP4 a Movies con IS_PENDING y sin entradas vacías en galería si falla.
- Perfiles igual de honestos: Equilibrado C75, Ligero ePSXe, Calidad 2x+CRT, Ultra 256 MB, 720/1080 suave (presentación bilineal, máximo interno 2x NEON). Misma firma: instala encima. Compilado no es probado: falta prueba en el realme C75.

## v1.13.1
- **🛡️ Endurecimiento de framebuffer y sala WiFi:** la asignación del framebuffer valida tamaños y maneja falta de memoria sin tumbar el juego; la sala WiFi admite máximo 8 invitados, con timeout de conexión y mensajes, contraseña y controles validados (tamaño y rangos).
- **Honesto:** es una versión de estabilidad/seguridad sobre v1.13.0; no promete más FPS ni funciones nuevas. Compilado no es probado: falta la prueba en el realme C75 (instalar encima, Pac-Man CUE multitrack con audio, perfiles y sala WiFi si se puede).

## v1.13.0
- **⚡ Perfiles de rendimiento (global en Ajustes y por juego en 🎛):** Equilibrado C75, Ligero tipo ePSXe, Calidad 2x+CRT, **Ultra ligero 256 MB** (1x, CD read-ahead chico, buffer de audio chico, frame buffer chico, rebobinado cada 30 s y máximo 3 puntos, frameskip auto solo si el audio se queda sin datos), **720p suave** y **1080p suave** buscando 60 FPS (2x NEON interno + presentación bilineal a 720/1080 de alto con CRT suave y frameskip auto de guarda). El HUD muestra el perfil activo junto a FPS/únicos.
- **Honesto:** PCSX ReARMed renderiza máximo 2x NEON; 720/1080 es presentación suave/supersampling para que se vea menos pixelado, no render nativo 1080p ni PGXP/Vulkan tipo DuckStation. En pantallas 720p el perfil 1080p suaviza por supersampling pero gasta más; si baja de 60, usa 720p o Ligero. Compilado no es probado: falta la prueba en el realme C75 (Pac-Man CUE multitrack en 256 MB, 720p y 1080p, música y FPS únicos).

## v1.12.4
- **🎵 Carpeta CUE multitrack abre en sitio (Pac-Man World):** al elegir la carpeta descomprimida sin copiar, la entrada se registraba pero al Jugar salia "No se pudo abrir en sitio". Causa: el nucleo reabria cada pista por la ruta `/proc/self/fd/N` y Android no deja reabrir asi un descriptor SAF de la tarjeta SD (el permiso es del proveedor de archivos, no de la app). Ahora el nucleo reutiliza el descriptor ya concedido con `dup()` (parche Orange en el VFS de PCSX ReARMed, aplicado en `build.sh`), sin duplicar archivos y con la musica de menu/historia de las pistas CD.
- **Respaldo automatico:** si aun asi el nucleo rechazara abrir en sitio, Orange copia solo el CUE y sus pistas a la cache temporal con sus nombres reales, juega desde ahi y lo borra al salir; la biblioteca sigue sin duplicar y tu carpeta no se toca. Borrar cache en Android tambien lo libera.

## v1.12.3
- **🎵 BIN+CUE multitrack (Pac-Man World):** un `.cue` importado solo (sin su Track 01 y pistas BIN de audio) ya no da el error generico "No se pudo abrir": al tocar Jugar, Orange detecta cuantas pistas faltan y ofrece repararlo eligiendo la carpeta descomprimida sin copiar (enlaza CUE + todas las pistas, musica de menu/historia, sin duplicar) o importando CUE + todos sus BIN a la vez. Importar copiando ya no acepta un CUE huerfano ni renombra archivos a " (2)" (rompia las referencias FILE del CUE); reimportar reemplaza con nombre exacto. Al registrar la carpeta completa se quita la entrada CUE rota duplicada.
- Fusionar la ROM: si, a **CHD** (un solo archivo, conserva pistas CD) o a un solo BIN+CUE; ISO/IMG suelto pierde las pistas de audio.

## v1.12.2
- **✏️ Editar controles: ocultar/mostrar botón por botón** (☰ en partida → Editar controles): cruceta ▲◀▶▼, △□○✕, L1/L2/R1/R2, SELECT, START y sticks L3/R3, cada uno con su interruptor 👁 Visible / 🚫 Oculto, contador de ocultos y **Mostrar todos**. Mientras editas, los ocultos se ven como fantasma al 25 % para saber dónde están; jugando no se dibujan ni reciben toques. Se guarda **por juego** (vertical y horizontal, cualquier estilo) y al mostrar un botón vuelve a su **sitio y tamaño exactos**, sin mover a los demás. El botón ☰ Menú nunca se puede ocultar.
- Sin cambios en audio/ZIP/CUE de v1.12.1: ZIP sin duplicar, BIN+CUE enlazado sin copiar y música CD-DA/XA siguen igual (pendiente re-probar en el teléfono la música de menú/historia de Pac-Man con BIN+CUE).

## v1.12.1
- **🎵 CUE sin copiar con música CD:** al añadir una carpeta sin copiar, si contiene `.cue` + sus `.bin`, Orange registra el CUE (no los BIN sueltos) y enlaza cada pista por descriptor SAF mediante un CUE temporal con rutas `/proc/self/fd/N`. Así suenan las pistas CD-DA (música de menú e historia de Pac-Man World) sin duplicar archivos. También funciona eligiendo el `.cue` y todos sus `.bin` a la vez en "Elegir archivo(s)". Toast de confirmación con nº de pistas de audio.
- Importante: un `.bin`/`.iso` suelto sin CUE no contiene pistas de audio; usa BIN+CUE, CHD o ZIP con CUE.

## v1.12.0
- **🎵 Música de menú e historia Pac-Man, causa raíz real:** en el código del núcleo (`cdrom.c`) `Config.Cdda/Config.Xa` son banderas de **apagado** (1 = no reproducir CD-DA / saltar XA; 0 = música ON). La opción correcta es `nocdaudio/noxadecoding = enabled`; v1.10.0/v1.11.0 las pusieron en `disabled` creyendo lo contrario y dejaron solo efectos SPU (cursor) sin música. Corregido y documentado en el código para no repetirlo.
- **🔇 SPU sin hilo siempre** (defecto del núcleo): el hilo SPU puede perder/glitchear audio XA/CD-DA de menús e historia; el resto del perfil ligero tipo ePSXe se mantiene.
- **💿 BIN+CUE suena completo:** si el juego es `.bin` y existe su `.cue` hermano (importado o dentro del ZIP), se carga el CUE, que es el que define las pistas CD de música. Si el BIN va suelto sin CUE, la app avisa claro que la música CD puede no sonar y recomienda BIN+CUE juntos o CHD.

## v1.11.0
- **📦 ZIP sin duplicar (como My Boy/DraStic):** añadir/importar un ZIP o escanear una carpeta con ZIP ya no descomprime el juego en los datos de la app. La biblioteca guarda solo una referencia ligera a tu ZIP original; al jugar se descomprime únicamente ese juego (con sus hermanos CUE/BIN) a la caché temporal y se borra al salir. Borrar caché en Android sí lo libera; ya no hace falta borrar datos completos. Cambiar disco también acepta ZIP sin duplicar.
- **🧹 Liberar espacio · ZIP sin duplicar** en Ajustes: borra el temporal ZIP en caché y descargas incompletas `.part`, y muestra cuánto ocupan los juegos importados copiando de antes (esos siguen en datos hasta borrarlos de la biblioteca y re-añadir su ZIP; estados y memory card se conservan).
- **🎮 9 estilos de controles** en Ajustes y en el menú de partida (☰ → Estilo de controles, cambia sin reiniciar el juego): Clásico Orange, Redondos como NES+SNES, Original PS1 gris, Neón morado, Azul cristal, Verde retro, Rosa, Cuadrados dorados y Palanca analógica grande (sticks mucho más grandes).

## v1.10.0
- **🎵 Música de menú Pac-Man corregida de raíz:** las claves heredadas `nocdaudio`/`noxadecoding` de PCSX ReARMed van invertidas; en v1.9.0 se pusieron en `enabled` y eso **apagaba** CD-DA/XA. Ahora van en `disabled`, que es lo que activa `Config.Cdda/Xa=1` en el núcleo. Nota honesta: un `.bin` suelto sin su `.cue` aún puede perder pistas CD-DA; BIN+CUE o CHD conserva las pistas.
- **⚡ Adiós baja a 30 por el perfil:** se restaura el perfil ligero tipo ePSXe de v1.8.0 (SPU en hilo, reverb apagado en ligero, CD read-ahead 32) que v1.9.0 había invertido, y el buffer de audio vuelve a 16 KB para no disparar frameskip por falsos underruns. Frameskip auto con intervalo máximo 1.
- **HUD honesto:** muestra velocidad de emulación y frames únicos por separado, p. ej. `60 FPS (30 únicos)`: muchos menús/juegos PS1 dibujan 30 frames únicos a velocidad completa; eso ya no se lee como que la emulación bajó a 30.
- Región NTSC/PAL con el valor exacto que espera el núcleo (antes minúsculas caían en PAL).

## v1.9.0
- **🐌 Lentitud con 59 FPS corregida:** el contador ahora cuenta frames nuevos presentados (no vueltas del bucle ni duplicados), no se repinta el mismo frame y el ritmo va por deadline absoluto sin acumular el redondeo de `sleep` (antes el juego podía ir lento aunque el HUD dijera 59). Frameskip ligero solo cuando el audio se queda sin datos, no por umbral.
- **🎵 Música de menú (CD/XA):** audio CD-DA y decodificación XA activados explícitamente, SPU sin hilo (causaba glitches/música ausente en algunos juegos) y reverb encendido. Nota honesta: un `.bin` suelto sin su `.cue` puede perder pistas CD-DA; con BIN+CUE o CHD la música de pistas suena completa.
- **🎮 Controles alineados:** L1/L2 y R1/R2 en la misma fila y altura con hueco, cruceta y △○✕□ en diamante compacto simétrico, sticks más pequeños sin encimarse con SELECT/START.
- **☰ Menú lateral deslizable:** en partida es cajón desde la derecha (desliza ← desde el borde para abrir, desliza → o toca fuera para cerrar, ☰ y atrás también); en la biblioteca la barra lateral se abre deslizando → desde el borde izquierdo y se cierra tocando fuera o deslizando ←.

## v1.8.0
- **⚡ Rendimiento ligero tipo ePSXe (activado por defecto, Ajustes):** 1x sin 2x ni filtros CRT, dithering apagado, frameskip automático real, GPU y SPU en hilo, reverb apagado e interpolación simple, CD read-ahead mayor y rebobinado cada 10 s para evitar tirones. Perfil por juego «Ligero tipo ePSXe» lo fuerza; Equilibrado/Calidad lo apagan en ese juego.
- **Frameskip auto corregido de raíz:** el puente ahora implementa el callback de estado del buffer de audio de libretro con la ocupación real de AudioTrack; antes el núcleo nunca recibía ese dato y el frameskip automático no saltaba frames.
- Audio por bloques en el puente nativo (antes muestra por muestra). Honesto: sigue sin PGXP/Vulkan/upscaling tipo DuckStation; la prioridad es fluidez tipo ePSXe, no gráficos.

## v1.7.0
- **🏅 RetroAchievements (perfil):** en Logros y Ajustes, vincula tu usuario + API key (solo en tu teléfono, sin contraseña) y consulta puntos hardcore/softcore; botón para abrir retroachievements.org. Honesto: sin rcheevos en PCSX ReARMed no hay desbloqueo oficial dentro del juego.
- **🎨 3 temas nuevos:** Negro OLED, Rojo y Cian (8 en total).
- **🖥 Aspecto de pantalla:** Original / Pantalla completa / Centrado sin estirar, en Ajustes y en el menú de partida (☰).
- Gráficos honestos: sin PGXP/Vulkan/upscaling tipo DuckStation porque PCSX ReARMed no los ofrece; la mejora sigue siendo 2x NEON + filtros CRT/scanlines.

## v1.6.0
- **📂 Añadir sin copiar (archivo o carpeta):** ISO/BIN/CHD/PBP/IMG/MDF/CBN/EXE se quedan donde están y se leen en sitio por el permiso de Android; ya no se duplica el juego ni pesa doble. Quitarlo de la biblioteca no borra tu archivo. Memory card, estados, portadas y trucos siguen igual (por nombre de juego). Cambiar disco también va sin copiar.
- **Límite honesto del ZIP:** el núcleo PCSX ReARMed no lee ZIP directo como ePSXe (sus formatos son bin/cue/img/mdf/pbp/toc/cbn/m3u/chd/iso/exe), así que un ZIP elegido en ➕ Importar juego se descomprime atómicamente en la biblioteca. CUE/M3U/TOC necesitan sus archivos hermanos: se importan copiando junto a ellos.
- Botones multitáctil por puntero (deslizar fuera suelta, volver a entrar pulsa; levantar un dedo no suelta si otro sigue) y sticks que solo siguen su dedo.
- Pausa única menú/segundo plano: el audio se pausa y se reanuda de verdad (antes, menú abierto → inicio → volver → seguir jugando dejaba el juego mudo).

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
- Temas: Naranja, Morado, Azul, Verde, Rosa, Negro OLED, Rojo, Cian
- Android 7+ (API 24), universal arm64/ARM/x86_64/x86
- **v1.5.0:** colecciones por etiquetas (buscar por juego/archivo/etiqueta), orden de biblioteca (nombre/más jugado/reciente/tamaño) y portadas online en lote solo para las que faltan, a pedido
- **v1.5.0:** trucos GameShark con búsqueda y favoritos ⭐; perfiles por juego Equilibrado C75 / Rendimiento C75 / Calidad (2x+CRT) además de ajustes finos por juego
- **v1.5.0:** captura y compartir, respaldo automático local (diario/3 días/semanal, últimos 3, se hace al abrir la app si venció), subir/bajar solo memory cards por WebDAV
- **v1.5.0:** sala WiFi con nombre, contraseña opcional, espectadores y chat de sala; mapeo de mando físico botón por botón; accesibilidad (botones grandes, controles más opacos); actualización con descarga directa del APK y notas

## Límites honestos
- **Sin juegos ni BIOS incluidos.** Importa solo archivos que tengas derecho a usar.
- Sin BIOS funciona con HLE limitado: algunos juegos fallan; con tu BIOS va mejor.
- La mejora 2x puede bajar FPS en celulares modestos; por defecto va apagada.
- Multijugador es local por WiFi (pantalla JPEG del anfitrión), no servidor en internet; el invitado necesita la misma WiFi.
- MP4 sin audio; si el celular no soporta el codificador, avisa y no graba.
- Sin PGXP ni mejora geométrica tipo DuckStation: el núcleo PCSX ReARMed no lo ofrece; la mejora es 2x NEON.
- El respaldo automático local se ejecuta al abrir la app si ya venció el plazo, no con la app cerrada.
- Sala WiFi nueva (nombre/clave/espectador/chat) requiere v1.5.0 en ambos teléfonos.

## Núcleo y licencia
Núcleo de emulación: **PCSX ReARMed** (proyecto libretro), licencia GPL-2.0.
Fuente: https://github.com/libretro/pcsx_rearmed — licencia en `app/src/main/assets/LICENSE-PCSX-ReARMed.txt`.
La interfaz Orange es código propio de zakponeck.

## Compilar
`./build.sh` (JDK 17, Android SDK 35, NDK r26) o desde GitHub → Actions → *Compilar Orange PS1* → Run workflow.
