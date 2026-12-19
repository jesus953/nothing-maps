# Cómo se hizo cada estilo

Este documento explica cómo están construidos los dos prototipos (`prototipos/minimapa.html` y `prototipos/bloques.html`): qué técnica usa cada parte, por qué y con qué valores. Sirve para entender el código y para que Claude Code pueda trasladarlo a Nothing Maps sin adivinar.

El código fuente separado está en `fuente/`:

```
fuente/compartido/aa.css, aa_rail.html, aa.js   ← marco de Android Auto (común)
fuente/minimapa/template.html, app.js            ← skin Minimapa
fuente/bloques/template.html, app.js             ← skin Bloques
fuente/build.py                                  ← junta plantilla + JS en un único HTML
```

Para regenerar un prototipo: `python3 build.py minimapa` (o `bloques`). Crea `index.html` dentro de esa carpeta.

---

## 1. Base común

### 1.1 Tecnología
- **three.js r128** (WebGL), cargado desde cdnjs. Sin frameworks: HTML, CSS y JavaScript a pelo, todo en un único archivo.
- **Un solo bucle `requestAnimationFrame`**: cada frame se calcula `dt` (limitado a 50 ms para que no haya saltos si la pestaña se congela) y se llaman en orden: movimiento → cámara → entorno/paleta → partículas → HUD → render.
- **Aleatoriedad determinista**: la función `hash(i, j, semilla)` devuelve un número entre 0 y 1 a partir de enteros. Así la ciudad sale siempre igual en cada carga, sin guardar datos. Encima de ella hay ruido de valor (`vnoise`) y ruido fractal (`fbm`) para las manchas de bosque, tierra o costas.

### 1.2 Marco de Android Auto
- La pantalla del coche se diseña a un **ancho lógico de 1280 px**. Su alto sale de la proporción de la ventana (entre 1,55:1 y 2,6:1, para cubrir pantallas normales y panorámicas). Todo el contenedor `#car` se escala con `transform: scale()` para caber en cualquier pantalla. En el móvil en vertical se muestra a 2:1 con el aviso «Gira el móvil».
- El canvas WebGL usa `pixelRatio = devicePixelRatio × escala`, para que se vea nítido aunque el contenedor esté reducido.
- La **barra lateral** imita la de Android Auto en pantallas anchas: reloj, cobertura y batería, la app activa con una marca azul, música, teléfono y, abajo, notificaciones, micrófono y el lanzador. Es solo decorado; en el coche real la dibuja Android Auto.
- Las **tarjetas** siguen la plantilla de navegación de la librería de apps para coche: maniobra arriba a la izquierda, «luego…» debajo, estimación de llegada abajo a la izquierda, barra de acciones arriba a la derecha y acciones del mapa (zoom y recentrar) a la derecha.

### 1.3 Ruta y movimiento (lo mismo en las dos skins)
1. **Puntos de paso** fijos en cruces de calles reales del mapa generado.
2. **Curvas en los giros**: en cada esquina se cortan los dos segmentos a un radio fijo y se une con una **curva de Bézier cuadrática** muestreada en 8–12 puntos. Así el coche gira suave sin salirse de la calzada.
3. **Tabla de longitud de arco**: se acumula la distancia entre puntos y `posAt(s)` devuelve la posición a una distancia `s` del inicio con búsqueda binaria e interpolación lineal. El coche avanza en metros, no en puntos.
4. **Velocidad**: el objetivo es la velocidad máxima, pero se limita según la distancia a la próxima maniobra, al semáforo o paso a nivel, y al destino (`vt = mín(...)`). La velocidad real se acerca al objetivo con suavizado exponencial, más rápido al frenar que al acelerar. «Frenando» = el objetivo está claramente por debajo de la velocidad actual.
5. **Rumbo**: es el ángulo entre la posición actual y la de 2–3 unidades más adelante. El rumbo del coche y el de la cámara se suavizan por separado (la cámara va con más retardo), y eso es lo que da la sensación de fluidez.
6. **Giros**: el sentido sale del producto vectorial 2D de los dos tramos (`d1.x·d2.y − d1.y·d2.x > 0` → derecha, con el eje Z hacia abajo en pantalla).

### 1.4 Cinta de la ruta (shader)
- La ruta es una **malla de cinta** (dos vértices por punto, desplazados a lo largo de la normal, con unión en inglete) que lleva un atributo `aS` = distancia acumulada.
- Un `ShaderMaterial` recibe `uCar` (distancia recorrida). Con eso, en la GPU:
  - **Bloques**: `discard` si `aS < uCar` → lo recorrido desaparece.
  - **Minimapa**: alfa con `smoothstep` → nace transparente delante de la flecha y se funde al fondo.
- Ventaja: no hay que regenerar geometría cada frame, solo actualizar un uniforme.

---

## 2. Skin «Minimapa» (Neon Coast: minimapa de neón de estilo retro costero)

### 2.1 Referencias y decisiones
De tu captura y de tu vídeo de gameplay saqué estas conclusiones:
- Colores **planos**, sin luces ni texturas: vegetación verde apagada, asfalto gris claro con bordes suaves, agua turquesa y arena beige.
- **Relieve casi inexistente**: los edificios apenas sobresalen.
- **Perspectiva moderada** con bruma en el horizonte.
- La **flecha** es un círculo negro con borde blanco a unos ¾ de la altura y gira dentro del círculo, porque el mapa sigue al jugador con retardo.
- **Waypoint, N e iconos** van montados **sobre la línea del borde** del panel cuando están fuera de la vista.

### 2.2 Mundo
- **Suelo**: un plano enorme del color de la vegetación. Encima, por cada manzana urbana, una **placa gris de esquinas redondeadas**. Lo que no es manzana (parques, afueras) se queda verde. La ciudad se limita a una zona con borde ondulado alrededor del centro (`urban()`); fuera solo quedan las avenidas.
- **Calles**: una cuadrícula de 56 unidades. Cada tercera línea es una avenida (semiancho de 5,4 frente a 3,4). Cada calle son dos cintas: un borde más ancho y oscuro y la calzada encima. Se cortan donde hay agua.
- **Agua**: la costa es una función seno (`coastX(z)`) convertida en polígono. La laguna es un círculo deformado con senos. Cada masa de agua lleva otro polígono 5 unidades mayor al 50 % de opacidad para suavizar el borde. La **arena** es una franja irregular paralela a la costa.
- **Autopista elevada**: un spline Catmull-Rom (centrípeto) con dos calzadas desplazadas a lo largo de la normal, a 1,6 de altura, más una cinta de sombra negra al 9 % desplazada en diagonal. Los edificios se apartan de su trazado.

### 2.3 Edificios suaves
- Cada manzana se divide en 1–3 × 1–2 parcelas con cortes algo irregulares. Algunas parcelas se dejan vacías.
- La huella es un **rectángulo redondeado** (radio de 1,2–3,4 con 4 segmentos por esquina). Se construye un **prisma propio**:
  - la **tapa** se triangula con `THREE.ShapeUtils.triangulateShape`, con el orden de vértices invertido para que mire hacia arriba (si no, se ilumina como si mirase al suelo y sale más oscura);
  - los **laterales** usan **normales promediadas** entre segmentos vecinos, para que las esquinas redondeadas se sombreen de forma continua.
- **Altura baja**: `0,45 + r·(0,6 + densidad·2,2)`. Muy de vez en cuando hay una torre ×2,2 cerca del centro.
- **Luz**: hemisférica 0,86 y direccional solo 0,22, así que los laterales quedan apenas más oscuros que el techo. El color del techo es algo más claro que la placa.
- **Sombra blanda**: la misma huella, plana, desplazada (+1,2; +1,2), un poco más grande, negra al 7 % y sin escribir en el depth buffer.
- Todo se **fusiona** en pocas mallas (placas, sombras y edificios), con un draw call por cada una.

### 2.4 Paleta dinámica
- Hay cuatro paletas (noche, amanecer, día y atardecer) con las mismas claves: suelo, calzada, borde, autopista, edificio, agua, vegetación, arena, niebla, fondo y la opacidad del brillo de la ruta.
- Hay **keyframes por hora** (0–5 noche, 6,6 amanecer, 9–16,6 día, 19,1 atardecer, 21 noche). Cada frame se busca el tramo actual y se interpola cada color con `smoothstep`.
- Encima van los **modificadores de clima**, también interpolados:
  - nublado: mezcla hacia el gris de igual luminancia y oscurece algo.
  - lluvia: oscurece, tiñe de azul, acerca la niebla y añade líneas de lluvia.
  - niebla: acerca la niebla y aclara su color.
- **Niebla de three.js** del color de la paleta, más un degradado CSS en la parte superior del panel (bruma de horizonte). El fondo exterior del panel también sigue la paleta.

### 2.5 Ruta Misión / Destino
- Son tres cintas superpuestas con el mismo shader: **glow** ancho y translúcido, **núcleo** opaco y **brillo central** mezclado con blanco.
- `alpha = smoothstep(1, 14, aS − uCar) · (1 − smoothstep(far·0,5, far, aS − uCar))`.
- El color es un uniforme que se interpola hacia el de la variante elegida: rosa #FF5FAE para Misión y azul #4F9DFF para Destino. El waypoint y la barra de la tarjeta de maniobra leen el mismo color mediante una variable CSS (`--route`).
- La ruta va por calles existentes y es más estrecha que la calzada (núcleo de 1,7 frente a 3,4–5,4).

### 2.6 Elementos 2D sobre el mapa
- Son `div` posicionados con `transform`. Cada frame se **proyecta** su punto 3D a coordenadas del panel con `Vector3.project(camera)`.
- **Anclaje al borde**: si el punto queda fuera (o detrás de la cámara, en cuyo caso se refleja), se traza un rayo desde la flecha hacia él y se corta con el rectángulo del panel. Ese punto de corte es donde se dibuja, encima del borde.
- **Brújula N**: se proyecta el vector norte (0, 0, −1) sobre los ejes de la cámara (`x = −sin(rumbo)`, `abajo = cos(rumbo)`) y se lleva hasta el borde con el mismo corte de rayo.
- **Flecha**: está fija en la proyección del coche y rota `−(rumboCoche − rumboCámara)`.
- **Iconos**: un set propio de 18 SVG (cuadrado redondeado, color por categoría, glifo oscuro y borde blanco; los importantes con anillo rojo). Cada uno está en un sitio que tiene sentido: la gasolinera y la comida junto a la ruta, el ancla en la costa, el avión y el golf en el campo, la casa en el destino.
- **«Tus recursos»**: un `<input type=file>` lee PNG con `FileReader`. El nombre del archivo (normalizado: sin acentos, minúsculas y guiones) se busca en la tabla `FILE` (`gasolinera` → gas…) y sustituye el contenido de todos los elementos de ese icono. Se guarda en `localStorage` dentro de un `try/catch`. El logo funciona igual.
- **Logo al parar**: un contador suma tiempo mientras la velocidad es < 0,4 unidades/s y, pasado 1 s, activa la clase `.on` (transición CSS de opacidad y desplazamiento).

### 2.7 Cámara
- Calcula altura, distancia atrás, mirada adelante y FOV a partir de la velocidad, de la cercanía al giro (se acerca en los cruces) y del zoom. Todos los parámetros se suavizan a unos 1,6 /s.
- La mirada adelante es corta respecto a la distancia atrás, para que la flecha quede hacia el 75 % de la altura, como en el juego.

### 2.8 Escenas de demostración
- **Semáforo**: 16 unidades antes del primer giro el coche frena hasta 0, espera 4 s (la tarjeta muestra un semáforo) y sigue. Sirve para ver el logo al parar.
- **Llegada**: espera 4 s en el destino, funde a negro, reinicia la ruta y vuelve a aparecer.

---

## 3. Skin «Bloques» (estilo Minecraft)

### 3.1 Referencias y decisiones
Del vídeo original saqué esto:
- Hierba lima pixelada, calles grises finas que no forman una cuadrícula perfecta, casas bajas de tablones naranja, edificios de piedra gris azulada y agua azul.
- Ruta roja fina, flecha blanca e iconos pixelados.
- La primera versión tenía edificios demasiado altos, una cuadrícula demasiado regular y la interfaz con fuente pixelada. Se corrigió.

### 3.2 Mundo y calles
- Hay una rejilla de **192 × 192 bloques** (1 bloque = 3 m) con margen alrededor de la ruta para que nunca se vea el final del mapa.
- **Calles**: unas pocas calles principales con nombre definidas como polilíneas (una avenida en **diagonal**, otras rectas y una **sinusoidal**, el Paseo del Río) y calles residenciales generadas en tramos de 11 bloques que aparecen al azar y nunca cruzan el agua.
- **Distancia a la calle**: los segmentos se reparten en cubos espaciales de 8 × 8 bloques. Así, para cada píxel solo se miran los segmentos cercanos. Con esa distancia se decide si es calzada, borde, hierba o solar edificable.
- **Agua**: un río con ancho variable que se curva y sale del mapa, y un lago de borde deformado. Los puentes salen solos: la calle se pinta encima del agua con tono de madera.
- **Vía del tren**: una franja horizontal con grava, traviesas cada 3 píxeles y dos carriles grises. Donde cruza la ruta se calcula su posición para el aviso de paso a nivel.

### 3.3 Suelo pixelado
- Es una **única textura** de 1536 × 1536 (8 texels por bloque) generada con `ImageData` píxel a píxel. Cada «píxel Minecraft» mide ¼ de bloque (2 × 2 texels).
- El color depende del tipo (calzada, borde, agua, vía, hierba, bosque, tierra) más un **ruido por píxel** del ±12 %, que es lo que da el aspecto de textura de bloque.
- Los **nombres de las calles** se pintan después con `fillText` sobre el canvas, girados según el tramo más largo y siempre legibles (ángulo entre −90° y 90°).
- **Filtro**: `NearestFilter` al ampliar (píxel duro) y mipmaps con anisotropía al reducir (sin parpadeo a lo lejos).

### 3.4 Edificios, árboles y texturas
- **Colocación**: las celdas a 0,6–5 bloques de una calle se recorren en orden aleatorio determinista y se intenta colocar un rectángulo. Si no cabe, se prueba con uno de 2 × 2. A veces se deja un bloque de separación.
  - **casa** (2–3 × 2–3): tablones con un **tejado escalonado** (una segunda caja más pequeña encima).
  - **edificio de piedra** (3–5 × 3–5): junto a calles principales o en el centro, a veces con un remate.
  - **casa gris** pequeña, para que haya más gris azulado como en el vídeo.
  - **solar o nave** baja de tablones.
- **Texturas 16 × 16 generadas por código**: tablones (cuatro tablas con juntas desplazadas y vetas), tejado más oscuro, piedra (ruido con manchas) y hojas (con huecos oscuros). Usan `RepeatWrapping` y NEAREST.
- **Cajas fusionadas** con UV en coordenadas del mundo (1 textura por bloque, en la tapa `xz` y en los laterales `xy`/`zy`), así la textura no se estira aunque la caja sea grande. Hay una malla por material y color por vértice para variar un poco el tono de cada edificio.
- **Árboles**: cubos de hojas en las zonas de bosque y alguno suelto.

### 3.5 Clima y nieve por shader
- `onBeforeCompile` inyecta código en el shader Lambert de three.js después de `#include <map_fragment>`:
  - **suelo**: detecta lo «verde» (`g − máx(r,b)`) y lo mezcla con blanco según `uSnow`. El agua apenas se blanquea. La calzada se oscurece con `uWet`.
  - **edificios**: un varying `vUp = normal.y` blanquea solo los techos cuando nieva.
- Hubo dos fallos que conviene saber:
  1. Los include de three.js se escriben `#include <map_fragment>`, **con los signos `<>`**. Sin ellos, el reemplazo no encuentra nada y no falla: simplemente no hace nada.
  2. three.js cachea los programas usando el texto de `onBeforeCompile`. Si dos materiales usan la misma función con variantes distintas, comparten shader. Se arregla con `customProgramCacheKey`.
- **Partículas**: lluvia como `LineSegments` (con inclinación según la velocidad) y nieve como `Points`, recicladas alrededor de la cámara. La **tormenta** genera relámpagos aleatorios: el cielo y una capa blanca se iluminan y luego se apagan de forma exponencial.

### 3.6 Día y noche
- La **altitud del sol** se calcula con la hora: `sin((h − 6) / 12 · π)`. De ella salen el color del cielo (noche → día, con un tinte anaranjado cerca del horizonte), la intensidad y el color de la luz direccional (cálida al amanecer y al atardecer, azulada de noche, cuando hace de luna) y la luz hemisférica.
- Hay **sol y luna cuadrados** (planos que miran a la cámara), **estrellas** que aparecen de noche y **nubes de cajas** que se desplazan y cuyo número depende del clima.
- **Antorchas**: cada 7 bloques a ambos lados de las calles con nombre hay un poste con cabeza (`InstancedMesh`) y un halo aditivo (`Points` con textura radial). Su intensidad depende de lo de noche que sea.
- **Sombras** reales del sol (PCF suave) que siguen al coche.

### 3.7 Iconos y textos
- Los **POI** son sprites con iconos de 16 × 16 dibujados a partir de mapas de caracteres (cada letra es un color) que flotan un poco. Debajo llevan una etiqueta blanca con contorno negro. Los nombres son inventados.
- La **flecha** es un chevron extruido blanco con contorno oscuro y una sombra radial en el suelo.

### 3.8 Reacción a la conducción
- La ruta late cerca de las maniobras y se ilumina al frenar. En el borde inferior aparece un brillo rojo al frenar.
- La cámara sube y abre el FOV con la velocidad y se acerca en los cruces. La tarjeta de giro se tiñe cuando quedan menos de 60 m.
- El aviso de paso a nivel aparece a menos de 160 m (se puede cerrar con OK) y el coche frena antes de la vía.

---

## 4. Cómo se comprobó

- **Chromium sin pantalla con Playwright** y WebGL por software (SwiftShader). Unos ganchos de prueba (`window.__t`) fijan la hora y el clima, saltan a un punto de la ruta, cambian la variante o pausan el coche.
- Con eso se hicieron capturas de día, atardecer, noche, lluvia y nieve, del semáforo, del paso a nivel y de la llegada, a 1280 × 640 (pantalla de coche) y a tamaño de móvil. También se revisaron los errores de consola (ninguno).
- El cargador de iconos se probó con PNG de prueba mediante `set_input_files`.
- **No** se ha probado en un móvil real, ni en el emulador de Android Auto (DHU), ni en el coche. Eso queda para la app.
