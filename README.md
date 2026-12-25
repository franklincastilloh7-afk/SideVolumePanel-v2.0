# Panel de volumen lateral (Android) — v2.0

Reemplaza el panel de volumen del sistema por un control lateral estilo Material, totalmente personalizable.

## Novedades de la v2.0

- Sliders sin línea horizontal: el relleno llega hasta el borde superior de la pista.
- Botón de subtítulos eliminado.
- En el panel ampliado, el botón **OK** vuelve al panel simple (con transición).
- Slider multimedia táctil corregido: si el sistema ignora `setStreamVolume`, se ajusta paso a paso como las teclas físicas.
- **Ajustes completos** (Apariencia, Tamaño y posición, Iconos, Animaciones, Comportamiento, Copia de seguridad) con vista previa en vivo del panel real.
- Temas: Material You, automático, claro, oscuro, AMOLED y personalizado (selector de color).
- Posición: borde derecho/izquierdo/superior/inferior, orientación vertical/horizontal, desplazamiento y separación.
- Iconos propios: cada icono se puede sustituir por una imagen PNG/JPG.
- Animaciones: apertura lateral, fundido, zoom o ninguna; velocidad ajustable; relleno suave; pulso del icono; porcentaje opcional; vibración háptica; desenfoque de fondo en el panel ampliado.
- Accesos del panel ampliado: ajustes de sonido, No molestar, micrófono, Bluetooth y ajustes de la app.

## Compilar

GitHub Actions (`.github/workflows/build.yml`) genera el APK en **Actions → Build APK → Artifacts**,
o abre la carpeta en Android Studio.

## Activar

1. Instala el APK y abre la app.
2. **Abrir ajustes de accesibilidad → Panel de volumen lateral → Activar.**
3. Android 13+ con APK instalado a mano: Ajustes → Aplicaciones → la app → ⋮ → **Permitir ajustes restringidos**.
4. Opcional: acceso a «No molestar» para el modo silencio total y el botón de No molestar.
5. En Realme/ColorOS: desactiva la optimización de batería de la app y permite el inicio automático.

## Estructura

```
app/src/main/java/com/example/side volume/
├── MainActivity.kt                 # estado del servicio y accesos
├── SettingsActivity.kt             # ajustes + vista previa en vivo
├── SettingsFragments.kt            # páginas de ajustes (apariencia, iconos, copia...)
├── PanelConfig.kt                  # claves, valores por defecto y paletas de color
├── IconProvider.kt                 # iconos por defecto y personalizados
├── ColorPreference.kt / ColorPickerDialog.kt
├── Backup.kt                       # exportar/importar ajustes (JSON)
├── VolumeAccessibilityService.kt   # intercepta las teclas de volumen
├── VolumePanelController.kt        # paneles, animaciones y lógica de volumen
└── VolumeSliderView.kt             # slider dibujado con Canvas
```

La carpeta `side volume` (con espacio) viene de tu repositorio; Kotlin no exige que coincida con el paquete,
pero puedes renombrarla a `sidevolume` si quieres.

## Si el slider multimedia sigue sin responder

Mira el registro: `adb logcat -s SideVolume`. Verás si `setStreamVolume` fue ignorado y se activó el modo paso a paso.

## Limitaciones

- No funciona con la pantalla apagada (Android no entrega teclas a los servicios de accesibilidad).
- Los iconos personalizados no se incluyen en la copia de seguridad JSON.
- Poner timbre/notificaciones a 0 puede requerir acceso a «No molestar» en algunos dispositivos.
