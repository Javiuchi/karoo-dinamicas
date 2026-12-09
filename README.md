# Dinámicas de ciclismo para Hammerhead Karoo

Extensión para Karoo 3 (y Karoo 2) que lee las dinámicas de ciclismo de unos pedales Favero Assioma duales por ANT+, las muestra en vivo con gráficos como los de un Garmin Edge, las graba en el FIT del Karoo y las analiza al terminar.

| Métrica | En vivo | Análisis en el Karoo | FIT del Karoo |
| --- | --- | --- | --- |
| Fase de potencia (FP), izq. y der. | Arcos + ángulos | Arcos medios y evolución | Developer fields (nativo tras el conversor) |
| Fase de potencia máxima | Arcos + ángulos | Arcos medios y evolución | Developer fields (nativo tras el conversor) |
| PCO (desplazamiento del centro de la plataforma) | Pedal con el punto de apoyo | Media, dispersión y evolución | Nativo (record 67/68, session 114/115) |
| Sentado / de pie | Posición, tiempo y veces | Tiempo, potencia y cadencia por posición | Evento nativo 44 + session 112/113 |
| Eficacia del par y suavidad | Campos numéricos | Medias | Nativo (record 43-46, session 101-104) |

## Instalación

1. Instala el APK en el Karoo. La forma más sencilla: abre en el móvil la página de la última versión de este repositorio (*Releases*), comparte el enlace de `karoo-dinamicas.apk` con la app **Hammerhead Companion** y acepta la instalación en el Karoo.
2. En el Karoo, **vincula los Assioma por Bluetooth** (Sensores › Añadir). Si estaban vinculados por ANT+, elimina ese sensor: el Karoo y la extensión comparten la radio ANT+ y quien abre primero el canal del medidor se lo queda. Con los pedales por Bluetooth, el Karoo sigue grabando potencia, cadencia y balance, y la extensión lee las dinámicas por ANT+.
3. Abre **Dinámicas** desde la lista de apps y extensiones del Karoo › *Pedales y ajustes* › *Buscar medidores* (pedalea un poco para despertar los pedales) y elige tu Assioma. También puedes dejar el modo automático. Con *Probar en vivo* ves el campo completo sin empezar una actividad.
4. Edita una página del perfil de ruta o de rodillo y añade los campos de **Dinámicas de ciclismo**.

## Campos

Gráficos (se recomienda media página o página completa):

- **Dinámicas (completo)**: arcos de FP y FP pico de las dos piernas, PCO de cada pie, potencia, balance y posición.
- **Fase de potencia**: los dos círculos de biela con los ángulos de inicio y fin.
- **PCO**: los dos pedales con el punto de apoyo (en mm, «ext» = hacia fuera).
- **Sentado / de pie**: posición actual, tiempo de pie y veces.

Numéricos: FP izq./der. y FP pico izq./der. (amplitud en grados), PCO izq./der. (mm), % de pie, veces de pie, eficacia del par y suavidad izq./der. Todos con media de 3 s.

## Análisis al terminar

La app guarda un registro segundo a segundo de cada actividad (en su carpeta privada) y muestra, por actividad y por vuelta: arcos medios, PCO medio con su distribución, reparto sentado/de pie con potencia y cadencia en cada posición, y gráficas de evolución de potencia, FP, FP pico y PCO.

## Garmin Connect, Intervals.icu y otras plataformas

- **Intervals.icu / Runalyze / GoldenCheetah**: suben el FIT del Karoo tal cual. Los developer fields aparecen como streams; PCO, eventos de posición, eficacia del par y suavidad son nativos.
- **Garmin Connect**: karoo-ext solo escribe valores escalares, y en el formato FIT la fase de potencia es una lista de ángulos. Por eso se graba como developer fields y hay que pasar el FIT por el **conversor** (`tools/conversor-fit.html`, también adjunto a cada versión) antes de subirlo a Garmin Connect. El conversor funciona en el navegador, no sube el fichero a ningún sitio, y escribe la fase de potencia en los campos nativos por segundo, por vuelta y de la actividad, junto con potencia y cadencia medias sentado/de pie.
- **Pendiente de comprobar**: que Garmin Connect muestre sus gráficas de Dinámicas para un FIT cuyo fabricante es Hammerhead. Los campos son los mismos que escribe un Edge.

## Si no aparecen datos

- El campo dice «Buscando pedales por ANT+»: pedalea para despertar los Assioma y comprueba que no estén vinculados al Karoo por ANT+.
- El campo dice «ANT+ ocupado»: el Karoo tiene todos los canales ANT+ en uso; quita sensores ANT+ que no uses.
- Hay potencia pero no arcos ni PCO: comprueba con la app Favero Assioma que los pedales tienen el firmware al día; las dinámicas solo se emiten por ANT+ y mientras se pedalea.

## Limitaciones conocidas

- El signo del PCO se interpreta como positivo = hacia el exterior del pedal. Si al compararlo con un Edge sale al revés, es un cambio de una línea en `DynamicsPainter.drawPedal`.
- La eficacia del par y la suavidad se escriben en los campos estándar suponiendo que el Karoo aplica la escala del perfil FIT a los valores en %. Hay que comprobarlo en el primer FIT real.
- Las vueltas del FIT (mensaje lap) no reciben datos de dinámicas desde el Karoo (karoo-ext no escribe en lap); el conversor sí los rellena.

## Compilar

GitHub Actions compila el APK en cada push (`.github/workflows/build.yml`) y publica la última compilación de `main` como versión *latest*. Para que las actualizaciones se instalen encima sin desinstalar, añade estos secretos al repositorio con una clave propia: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Sin ellos se usa una clave de depuración guardada en la caché del flujo.

En local: Android Studio, JDK 17 y en `local.properties` `gpr.user` y `gpr.key` (un token de GitHub con permiso `read:packages`) para descargar karoo-ext.

Pruebas: `./gradlew testDebugUnitTest` (lógica de páginas ANT+, estadísticas y registro) y `node tools/test/prueba-conversor.mjs` (conversor, con `npm install @garmin/fitsdk`).

## Créditos y licencias

- Decodificación de páginas ANT+ y esquema de reconexión del canal adaptados de [KPower](https://github.com/lockevod/Karoo-KPower) (MIT, © 2024 Enderthor).
- [karoo-ext](https://github.com/hammerheadnav/karoo-ext) de Hammerhead (Apache 2.0).
- Librería ANT para Android de Dynastream Innovations (`app/libs/android_antlib_4-16-0.aar`), sujeta a su propia licencia.
- [Garmin FIT JavaScript SDK](https://github.com/garmin/fit-javascript-sdk) en el conversor (licencia FIT Protocol).
- Proyecto no afiliado a Hammerhead, SRAM, Garmin ni Favero.
