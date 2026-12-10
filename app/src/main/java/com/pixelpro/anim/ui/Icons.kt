package com.pixelpro.anim.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Jeu d'icônes au trait propre à PixelPro Anim (dessinées pour l'application, grille 24 × 24).
 * Chaque icône est un tracé de type SVG simplifié (commandes M L H V C Q Z, absolues ou relatives)
 * et des cercles « O cx cy r ». Style deux tons : après « | », les formes de l'aplat léger posé sous le trait
 * (bleu PixelPro sous une icône foncée, blanc translucide sous une icône claire). Rendu net à toutes les tailles.
 */
object Icons {

    private val DATA = mapOf(
        "back" to "M15 5 L8 12 L15 19",
        "fmt_wide" to "M4.7 6.5 H19.3 Q21.5 6.5 21.5 8.7 V15.3 Q21.5 17.5 19.3 17.5 H4.7 Q2.5 17.5 2.5 15.3 V8.7 Q2.5 6.5 4.7 6.5 Z | M4.7 6.5 H19.3 Q21.5 6.5 21.5 8.7 V15.3 Q21.5 17.5 19.3 17.5 H4.7 Q2.5 17.5 2.5 15.3 V8.7 Q2.5 6.5 4.7 6.5 Z",
        "fmt_tall" to "M8.7 2.5 H15.3 Q17.5 2.5 17.5 4.7 V19.3 Q17.5 21.5 15.3 21.5 H8.7 Q6.5 21.5 6.5 19.3 V4.7 Q6.5 2.5 8.7 2.5 Z | M8.7 2.5 H15.3 Q17.5 2.5 17.5 4.7 V19.3 Q17.5 21.5 15.3 21.5 H8.7 Q6.5 21.5 6.5 19.3 V4.7 Q6.5 2.5 8.7 2.5 Z",
        "fmt_square" to "M6.7 4.5 H17.3 Q19.5 4.5 19.5 6.7 V17.3 Q19.5 19.5 17.3 19.5 H6.7 Q4.5 19.5 4.5 17.3 V6.7 Q4.5 4.5 6.7 4.5 Z | M6.7 4.5 H17.3 Q19.5 4.5 19.5 6.7 V17.3 Q19.5 19.5 17.3 19.5 H6.7 Q4.5 19.5 4.5 17.3 V6.7 Q4.5 4.5 6.7 4.5 Z",
        "warning" to "M12 4 L21 19.5 H3 Z M12 10 V14 O12 16.8 0.9 | M12 4 L21 19.5 H3 Z",
        "pencil" to "M4 20 L5 15.5 L15.5 5 Q16.5 4 17.5 5 L19 6.5 Q20 7.5 19 8.5 L8.5 19 Z M13.5 7 L17 10.5 | M4 20 L5 15.5 L8.5 19 Z",
        "grade" to "M4 20 C9 20 9 4 20 4 M4 4 V20 H20 | M4 20 C9 20 9 4 20 4 V20 Z",
        "undo" to "M9 6.5 L4.5 11 L9 15.5 M4.5 11 H14.5 C17.5 11 20 13.2 20 16 C20 18.8 17.5 19.5 15.5 19.5",
        "redo" to "M15 6.5 L19.5 11 L15 15.5 M19.5 11 H9.5 C6.5 11 4 13.2 4 16 C4 18.8 6.5 19.5 8.5 19.5",
        "more" to "O12 5 1.5 O12 12 1.5 O12 19 1.5",
        "brush" to "M14.6 9.4 L20.5 3.5 M13.4 8.2 L15.8 10.6 L13.6 12.8 L11.2 10.4 Z M11.2 10.4 C8 10.5 6 12.5 5.6 15.2 C5.3 17.3 4.6 18.6 3.5 19.6 C7 20.2 10.6 19.2 12.3 16.8 C13.3 15.4 13.7 14 13.6 12.8 Z | M11.2 10.4 C8 10.5 6 12.5 5.6 15.2 C5.3 17.3 4.6 18.6 3.5 19.6 C7 20.2 10.6 19.2 12.3 16.8 C13.3 15.4 13.7 14 13.6 12.8 Z",
        "eraser" to "M4 15 L13 6 C14 5 15 5 16 6 L19 9 C20 10 20 11 19 12 L12 19 H7 Z M8 11 L14 17 M15 20 H20 | M4 15 L8 11 L14 17 L12 19 H7 Z",
        "lasso" to "M12 4.5 C17 4.5 20.5 6.8 20.5 9.8 C20.5 12.8 16.6 14.8 12 14.8 C7.4 14.8 3.5 12.8 3.5 9.8 C3.5 6.8 7 4.5 12 4.5 Z M8 14.2 C6.2 15.2 6.4 17.2 8 18 C9 18.6 9.2 19.6 8.4 21 O8.2 14.4 1.3 | M12 4.5 C17 4.5 20.5 6.8 20.5 9.8 C20.5 12.8 16.6 14.8 12 14.8 C7.4 14.8 3.5 12.8 3.5 9.8 C3.5 6.8 7 4.5 12 4.5 Z",
        "fill" to "M4.5 11 L11 4.5 L18.5 12 L12 18.5 Z M7.5 3 L11 4.5 M19 14.5 C19 14.5 21.2 17.4 21.2 18.8 C21.2 20 20.2 21 19 21 C17.8 21 16.8 20 16.8 18.8 C16.8 17.4 19 14.5 19 14.5 Z | M4.5 11 H17.5 L18.5 12 L12 18.5 Z M19 14.5 C19 14.5 21.2 17.4 21.2 18.8 C21.2 20 20.2 21 19 21 C17.8 21 16.8 20 16.8 18.8 C16.8 17.4 19 14.5 19 14.5 Z",
        "text" to "M5 7 V5 H19 V7 M12 5 V19 M9 19 H15",
        "shapes" to "M5.3 3.5 H10.7 Q12.5 3.5 12.5 5.3 V10.7 Q12.5 12.5 10.7 12.5 H5.3 Q3.5 12.5 3.5 10.7 V5.3 Q3.5 3.5 5.3 3.5 Z O16 16 4.6 | O16 16 4.6",
        "line" to "M5.5 18.5 L18.5 5.5 O5.5 18.5 1.6 O18.5 5.5 1.6",
        "polyline" to "M4 18 L9 7 L15 14 L20 5 O4 18 1.5 O9 7 1.5 O15 14 1.5 O20 5 1.5",
        "rect" to "M6 6 H18 Q20 6 20 8 V16 Q20 18 18 18 H6 Q4 18 4 16 V8 Q4 6 6 6 Z | M6 6 H18 Q20 6 20 8 V16 Q20 18 18 18 H6 Q4 18 4 16 V8 Q4 6 6 6 Z",
        "ellipse" to "O12 12 8 | O12 12 8",
        "picker" to "M13.8 7.2 L16.8 10.2 M15.3 8.7 L16.1 7.9 M15.3 8.7 L7 17 Q5.8 18.2 5 19.2 O17.8 6.2 2.4 O4.4 20.2 0.9 | O17.8 6.2 2.4 M10 14 L7 17 Q5.8 18.2 5 19.2 L8.5 16.5 Z",
        "transform" to "M12 3 V21 M3 12 H21 M9 6 L12 3 L15 6 M9 18 L12 21 L15 18 M6 9 L3 12 L6 15 M18 9 L21 12 L18 15 | O12 12 2.6",
        "stamp" to "M9.5 3.5 H14.5 V9 L18.5 11 Q19.5 11.5 19.5 12.5 V15 H4.5 V12.5 Q4.5 11.5 5.5 11 L9.5 9 Z M5 19.5 H19 | M4.5 15 V12.5 Q4.5 11.5 5.5 11 H18.5 Q19.5 11.5 19.5 12.5 V15 Z",
        "cut" to "O6.5 6.5 2.7 O6.5 17.5 2.7 M8.6 8.2 L20 16.8 M8.6 15.8 L20 7.2 | O6.5 6.5 2.7 O6.5 17.5 2.7",
        "axis" to "M12 3 V5.5 M12 8.5 V10.5 M12 13.5 V15.5 M12 18.5 V21 M3.5 12 H9 M15 12 H20.5 M6 9.5 L3.5 12 L6 14.5 M18 9.5 L20.5 12 L18 14.5 | O12 12 2.2",
        "reference" to "M5.7 4.5 H18.3 Q20.5 4.5 20.5 6.7 V17.3 Q20.5 19.5 18.3 19.5 H5.7 Q3.5 19.5 3.5 17.3 V6.7 Q3.5 4.5 5.7 4.5 Z M3.5 15.5 L8.5 11 L12.5 14.5 L15 12.5 L20.5 17 O15.8 8.8 1.5 | M3.5 15.5 L8.5 11 L12.5 14.5 L15 12.5 L20.5 17 V17.3 Q20.5 19.5 18.3 19.5 H5.7 Q3.5 19.5 3.5 17.3 Z",
        "blend" to "O8.5 12 5.5 O15.5 12 5.5 | O8.5 12 5.5 O15.5 12 5.5",
        "pressure" to "M3 17.5 C7 17.5 8 6.5 12 6.5 C16 6.5 17 17.5 21 17.5 | M3 17.5 C7 17.5 8 6.5 12 6.5 C16 6.5 17 17.5 21 17.5 Z",
        "bone" to "M7.8 7.8 L16.2 16.2 O5 8.2 2 O8.2 5 2 O19 15.8 2 O15.8 19 2 | O5 8.2 2 O8.2 5 2 O19 15.8 2 O15.8 19 2",
        "play" to "M8 5.6 Q8 4.2 9.2 4.9 L18.9 11.1 Q20 12 18.9 12.9 L9.2 19.1 Q8 19.8 8 18.4 Z | M8 5.6 Q8 4.2 9.2 4.9 L18.9 11.1 Q20 12 18.9 12.9 L9.2 19.1 Q8 19.8 8 18.4 Z",
        "pause" to "M7.7 5 H8.9 Q10.1 5 10.1 6.2 V17.8 Q10.1 19 8.9 19 H7.7 Q6.5 19 6.5 17.8 V6.2 Q6.5 5 7.7 5 Z M15.1 5 H16.3 Q17.5 5 17.5 6.2 V17.8 Q17.5 19 16.3 19 H15.1 Q13.9 19 13.9 17.8 V6.2 Q13.9 5 15.1 5 Z | M7.7 5 H8.9 Q10.1 5 10.1 6.2 V17.8 Q10.1 19 8.9 19 H7.7 Q6.5 19 6.5 17.8 V6.2 Q6.5 5 7.7 5 Z M15.1 5 H16.3 Q17.5 5 17.5 6.2 V17.8 Q17.5 19 16.3 19 H15.1 Q13.9 19 13.9 17.8 V6.2 Q13.9 5 15.1 5 Z",
        "prev" to "M17.5 6 L10 12 L17.5 18 Z M6.5 6 V18 | M17.5 6 L10 12 L17.5 18 Z",
        "next" to "M6.5 6 L14 12 L6.5 18 Z M17.5 6 V18 | M6.5 6 L14 12 L6.5 18 Z",
        "first" to "M20 6.5 L14 12 L20 17.5 Z M14 6.5 L8 12 L14 17.5 Z M5 6 V18 | M20 6.5 L14 12 L20 17.5 Z M14 6.5 L8 12 L14 17.5 Z",
        "last" to "M4 6.5 L10 12 L4 17.5 Z M10 6.5 L16 12 L10 17.5 Z M19 6 V18 | M4 6.5 L10 12 L4 17.5 Z M10 6.5 L16 12 L10 17.5 Z",
        "music" to "M9 17 V5.5 L19 3.5 V15 M9 9 L19 7 O6.8 17 2.3 O16.8 15 2.3 | O6.8 17 2.3 O16.8 15 2.3",
        "layers" to "M12 3.8 L20.5 8 L12 12.2 L3.5 8 Z M3.5 12 L12 16.2 L20.5 12 M3.5 16 L12 20.2 L20.5 16 | M12 3.8 L20.5 8 L12 12.2 L3.5 8 Z",
        "plus" to "M12 5 V19 M5 12 H19",
        "copy" to "M10 8 H18 Q20 8 20 10 V18 Q20 20 18 20 H10 Q8 20 8 18 V10 Q8 8 10 8 Z M5 15.5 Q4 15.5 4 14.5 V6 Q4 4 6 4 H14.5 Q15.5 4 15.5 5 | M10 8 H18 Q20 8 20 10 V18 Q20 20 18 20 H10 Q8 20 8 18 V10 Q8 8 10 8 Z",
        "onion" to "O9.5 12 6.5 O14.5 12 6.5 | O14.5 12 6.5",
        "close" to "M6 6 L18 18 M18 6 L6 18",
        "gear" to "M11.2 3.4 L12.8 3.4 L13.9 5.9 L15 6.4 L17.5 5.4 L18.6 6.5 L17.6 9 L18.1 10.1 L20.6 11.2 L20.6 12.8 L18.1 13.9 L17.6 15 L18.6 17.5 L17.5 18.6 L15 17.6 L13.9 18.1 L12.8 20.6 L11.2 20.6 L10.1 18.1 L9 17.6 L6.5 18.6 L5.4 17.5 L6.4 15 L5.9 13.9 L3.4 12.8 L3.4 11.2 L5.9 10.1 L6.4 9 L5.4 6.5 L6.5 5.4 L9 6.4 L10.1 5.9 Z O12 12 2.8 | M11.2 3.4 L12.8 3.4 L13.9 5.9 L15 6.4 L17.5 5.4 L18.6 6.5 L17.6 9 L18.1 10.1 L20.6 11.2 L20.6 12.8 L18.1 13.9 L17.6 15 L18.6 17.5 L17.5 18.6 L15 17.6 L13.9 18.1 L12.8 20.6 L11.2 20.6 L10.1 18.1 L9 17.6 L6.5 18.6 L5.4 17.5 L6.4 15 L5.9 13.9 L3.4 12.8 L3.4 11.2 L5.9 10.1 L6.4 9 L5.4 6.5 L6.5 5.4 L9 6.4 L10.1 5.9 Z",
        "grid" to "M6.2 4 H17.8 Q20 4 20 6.2 V17.8 Q20 20 17.8 20 H6.2 Q4 20 4 17.8 V6.2 Q4 4 6.2 4 Z M9.3 4 V20 M14.7 4 V20 M4 9.3 H20 M4 14.7 H20",
        "image" to "M5.7 4.5 H18.3 Q20.5 4.5 20.5 6.7 V17.3 Q20.5 19.5 18.3 19.5 H5.7 Q3.5 19.5 3.5 17.3 V6.7 Q3.5 4.5 5.7 4.5 Z M3.5 16 L8.5 11 L12.5 15 L15 12.5 L20.5 18 O15.8 8.8 1.5 | M3.5 16 L8.5 11 L12.5 15 L15 12.5 L20.5 18 Q20.3 19.5 18.3 19.5 H5.7 Q3.5 19.5 3.5 17.3 Z",
        "camera" to "M5 7 H13.5 Q15.5 7 15.5 9 V15 Q15.5 17 13.5 17 H5 Q3 17 3 15 V9 Q3 7 5 7 Z M15.5 10.5 L20 8 Q21 7.6 21 8.6 V15.4 Q21 16.4 20 16 L15.5 13.5 | M5 7 H13.5 Q15.5 7 15.5 9 V15 Q15.5 17 13.5 17 H5 Q3 17 3 15 V9 Q3 7 5 7 Z",
        "sparkle" to "M12 3 L13.8 10.2 L21 12 L13.8 13.8 L12 21 L10.2 13.8 L3 12 L10.2 10.2 Z M19 3 V6 M17.5 4.5 H20.5 | M12 3 L13.8 10.2 L21 12 L13.8 13.8 L12 21 L10.2 13.8 L3 12 L10.2 10.2 Z",
        "export" to "M12 15 V4 M8 8 L12 4 L16 8 M5 13 V17.5 Q5 19.5 7 19.5 H17 Q19 19.5 19 17.5 V13",
        "home" to "M4.5 10.5 L12 4 L19.5 10.5 M6.5 9 V18.5 Q6.5 20 8 20 H16 Q17.5 20 17.5 18.5 V9 M10 20 V15 H14 V20 | M6.5 9 L12 4.3 L17.5 9 V18.5 Q17.5 20 16 20 H14 V15 H10 V20 H8 Q6.5 20 6.5 18.5 Z",
        "trash" to "M4 7.5 H20 M9.5 7.5 V5 Q9.5 4 10.5 4 H13.5 Q14.5 4 14.5 5 V7.5 M7 8 L7.9 18.6 Q8 20 9.4 20 H14.6 Q16 20 16.1 18.6 L17 8 M10.3 11 V16.5 M13.7 11 V16.5 | M7 8 L7.9 18.6 Q8 20 9.4 20 H14.6 Q16 20 16.1 18.6 L17 8 Z",
        "check" to "M5 12.5 L10 17.5 L19 6.5",
        "key" to "M12 3.8 L19.2 11 Q20.2 12 19.2 13 L12 20.2 L4.8 13 Q3.8 12 4.8 11 Z | M12 3.8 L19.2 11 Q20.2 12 19.2 13 L12 20.2 L4.8 13 Q3.8 12 4.8 11 Z",
        "film" to "M6 4 H18 Q20 4 20 6 V18 Q20 20 18 20 H6 Q4 20 4 18 V6 Q4 4 6 4 Z M8 4 V20 M16 4 V20 M4 8 H8 M4 12 H8 M4 16 H8 M16 8 H20 M16 12 H20 M16 16 H20 | M8 4 H16 V20 H8 Z",
        "mouth" to "M3.5 11 C6.5 8.6 9.5 9.2 12 10.6 C14.5 9.2 17.5 8.6 20.5 11 C17.5 17 6.5 17 3.5 11 Z M5.5 11.5 C9 12.8 15 12.8 18.5 11.5 | M3.5 11 C6.5 8.6 9.5 9.2 12 10.6 C14.5 9.2 17.5 8.6 20.5 11 C17.5 17 6.5 17 3.5 11 Z",
        "swap" to "M5 8 H18 M14 4 L18 8 L14 12 M19 16 H6 M10 12 L6 16 L10 20",
        "timer" to "O12 13.5 7.2 M12 13.5 L12 9.5 M10 3 H14 M12 3 V6.3 M18.2 7.2 L19.4 6 | O12 13.5 7.2",
        "flag" to "M6 21 V4 M6 4.5 H17.5 Q18.5 4.5 18 5.4 L15.8 8.7 L18 12.1 Q18.5 13 17.5 13 H6 | M6 4.5 H17.5 Q18.5 4.5 18 5.4 L15.8 8.7 L18 12.1 Q18.5 13 17.5 13 H6 Z",
        "flip" to "M12 3 V5.5 M12 8.5 V11 M12 13.5 V16 M12 18.5 V21 M9.5 6.5 L3.5 17.5 H9.5 Z M14.5 6.5 L20.5 17.5 H14.5 Z | M9.5 6.5 L3.5 17.5 H9.5 Z",
        "fullscreen" to "M4 9 V6 Q4 4 6 4 H9 M15 4 H18 Q20 4 20 6 V9 M20 15 V18 Q20 20 18 20 H15 M9 20 H6 Q4 20 4 18 V15",
        "save" to "M5 6 Q5 4 7 4 H16 L20 8 V18 Q20 20 18 20 H7 Q5 20 5 18 Z M8.5 4 V8.5 H15 V4 M8.5 20 V14 H16.5 V20 | M8.5 14 H16.5 V20 H8.5 Z",
        "help" to "O12 12 9 M9.5 9.5 C9.5 7 14.5 7 14.5 9.5 C14.5 11.5 12 11.5 12 14 O12 17 0.9 | O12 12 9",
        "user" to "O12 7.5 3.8 M4.8 20 C4.8 15.6 8 13.2 12 13.2 C16 13.2 19.2 15.6 19.2 20 | O12 7.5 3.8 M4.8 20 C4.8 15.6 8 13.2 12 13.2 C16 13.2 19.2 15.6 19.2 20 Z",
        "book" to "M12 6.5 C9.5 4.8 6.5 4.6 4 5.4 V18.8 C6.5 18 9.5 18.2 12 20 C14.5 18.2 17.5 18 20 18.8 V5.4 C17.5 4.6 14.5 4.8 12 6.5 Z M12 6.5 V20 | M12 6.5 C9.5 4.8 6.5 4.6 4 5.4 V18.8 C6.5 18 9.5 18.2 12 20 C14.5 18.2 17.5 18 20 18.8 V5.4 C17.5 4.6 14.5 4.8 12 6.5 Z",
        "palette" to "M12 3.8 C7.2 3.8 3.8 7.6 3.8 12 C3.8 16.4 7.2 20.2 11.2 20.2 C13.2 20.2 13.4 18.4 12.4 17.2 C11.4 15.6 12.8 14.2 14.6 14.2 H16.8 C19 14.2 20.2 12.8 20.2 10.8 C20.2 6.8 16.6 3.8 12 3.8 Z O8 11.3 1.2 O10.6 7.6 1.2 O15.2 7.8 1.2 | M12 3.8 C7.2 3.8 3.8 7.6 3.8 12 C3.8 16.4 7.2 20.2 11.2 20.2 C13.2 20.2 13.4 18.4 12.4 17.2 C11.4 15.6 12.8 14.2 14.6 14.2 H16.8 C19 14.2 20.2 12.8 20.2 10.8 C20.2 6.8 16.6 3.8 12 3.8 Z",
        "keyboard" to "M4.5 6.5 H19.5 Q21.5 6.5 21.5 8.5 V15.5 Q21.5 17.5 19.5 17.5 H4.5 Q2.5 17.5 2.5 15.5 V8.5 Q2.5 6.5 4.5 6.5 Z M7.5 14 H16.5 O6.5 10 0.8 O9.8 10 0.8 O13.2 10 0.8 O16.6 10 0.8 | M4.5 6.5 H19.5 Q21.5 6.5 21.5 8.5 V15.5 Q21.5 17.5 19.5 17.5 H4.5 Q2.5 17.5 2.5 15.5 V8.5 Q2.5 6.5 4.5 6.5 Z",
        "info" to "O12 12 9 M12 11 V16.5 O12 7.8 0.9 | O12 12 9",
        "wand" to "M4 20 L14.5 9.5 M12.5 7.5 L16.5 11.5 M17 3 V5.5 M20.8 7 H18.3 M19.8 4.2 L18.3 5.7 M10.5 4 L11.5 5 | M12.5 7.5 L14.5 9.5 L16.5 11.5 L18.2 9.8 L14.2 5.8 Z",
        "eye" to "M2.5 12 C5.5 6.5 18.5 6.5 21.5 12 C18.5 17.5 5.5 17.5 2.5 12 Z O12 12 3.2 | O12 12 3.2",
        "lock" to "M7 10.5 H17 Q19 10.5 19 12.5 V18.5 Q19 20.5 17 20.5 H7 Q5 20.5 5 18.5 V12.5 Q5 10.5 7 10.5 Z M8.5 10.5 V7.5 C8.5 3.5 15.5 3.5 15.5 7.5 V10.5 M12 14.5 V16.5 | M7 10.5 H17 Q19 10.5 19 12.5 V18.5 Q19 20.5 17 20.5 H7 Q5 20.5 5 18.5 V12.5 Q5 10.5 7 10.5 Z",
        "sound" to "M4 9.5 Q4 8.8 4.8 8.8 H8 L12.4 5.2 Q13 4.8 13 5.6 V18.4 Q13 19.2 12.4 18.8 L8 15.2 H4.8 Q4 15.2 4 14.5 Z M16 9 C17.5 10.5 17.5 13.5 16 15 M18.5 6.5 C21.5 9.5 21.5 14.5 18.5 17.5 | M4 9.5 Q4 8.8 4.8 8.8 H8 L12.4 5.2 Q13 4.8 13 5.6 V18.4 Q13 19.2 12.4 18.8 L8 15.2 H4.8 Q4 15.2 4 14.5 Z",
    )

    val names: Set<String> get() = DATA.keys

    private class Shape(val line: Path, val dots: List<FloatArray>, val fill: Path?, val fillDots: List<FloatArray>)

    private val cache = HashMap<String, Shape>()

    private fun get(name: String): Shape = cache.getOrPut(name) {
        val d = DATA[name] ?: DATA.getValue("help")
        val (lineDef, fillDef) = d.split('|').let { it[0] to it.getOrNull(1) }
        val (lp, lc) = parse(lineDef)
        val fl = fillDef?.takeIf { it.isNotBlank() }?.let { parse(it) }
        Shape(lp, lc, fl?.first?.takeIf { !it.isEmpty }, fl?.second ?: emptyList())
    }

    /** Tracé 24 × 24 et cercles du trait d'une icône. */
    fun shape(name: String): Pair<Path, List<FloatArray>> = get(name).let { it.line to it.dots }

    /** L'icône a-t-elle un aplat (style deux tons) ? */
    fun hasFill(name: String): Boolean = get(name).let { it.fill != null || it.fillDots.isNotEmpty() }

    /** Teinte de l'aplat : bleu sous une icône foncée, la couleur du trait (translucide) sous une icône claire. */
    var duoTint = 0xFF1F6FEB.toInt()

    private fun isLight(c: Int) = (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000 > 170

    private fun parse(d: String): Pair<Path, List<FloatArray>> {
        val path = Path()
        val circles = ArrayList<FloatArray>()
        val tok = Regex("[MLHVCQZOmlhvcqzo]|-?\\d*\\.?\\d+").findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = 'M'
        var x = 0f; var y = 0f; var sx = 0f; var sy = 0f
        fun n() = tok[i++].toFloat()
        while (i < tok.size) {
            val t = tok[i]
            if (t[0].isLetter()) { cmd = t[0]; i++ }
            val rel = cmd.isLowerCase()
            val ox = if (rel) x else 0f
            val oy = if (rel) y else 0f
            when (cmd.uppercaseChar()) {
                'M' -> { x = ox + n(); y = oy + n(); path.moveTo(x, y); sx = x; sy = y; cmd = if (rel) 'l' else 'L' }
                'L' -> { x = ox + n(); y = oy + n(); path.lineTo(x, y) }
                'H' -> { x = ox + n(); path.lineTo(x, y) }
                'V' -> { y = oy + n(); path.lineTo(x, y) }
                'C' -> {
                    val a = ox + n(); val b = oy + n(); val c = ox + n(); val e = oy + n()
                    x = ox + n(); y = oy + n(); path.cubicTo(a, b, c, e, x, y)
                }
                'Q' -> { val a = ox + n(); val b = oy + n(); x = ox + n(); y = oy + n(); path.quadTo(a, b, x, y) }
                'Z' -> { path.close(); x = sx; y = sy }
                'O' -> circles.add(floatArrayOf(n(), n(), n()))
                else -> i++
            }
        }
        return path to circles
    }

    /** Dessine l'icône dans [r] (le tracé est mis à l'échelle de la grille 24 × 24). */
    fun draw(c: Canvas, name: String, r: RectF, color: Int, stroke: Float = 1.9f, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
        val sh = get(name)
        val path = sh.line
        val circles = sh.dots
        val k = minOf(r.width(), r.height()) / 24f
        c.save()
        c.translate(r.centerX() - 12f * k, r.centerY() - 12f * k)
        c.scale(k, k)
        paint.reset()
        paint.isAntiAlias = true
        if (sh.fill != null || sh.fillDots.isNotEmpty()) {
            // Aplat léger sous le trait
            val light = isLight(color)
            val base = if (light) color else duoTint
            val a = (android.graphics.Color.alpha(color) * (if (light) 0.32f else 0.2f)).toInt()
            paint.style = Paint.Style.FILL
            paint.color = (base and 0x00FFFFFF) or (a shl 24)
            sh.fill?.let { c.drawPath(it, paint) }
            for (ci in sh.fillDots) c.drawCircle(ci[0], ci[1], ci[2], paint)
        }
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, paint)
        for (ci in circles) {
            // Petits cercles (points) pleins, grands cercles au trait
            paint.style = if (ci[2] <= 1.6f) Paint.Style.FILL else Paint.Style.STROKE
            c.drawCircle(ci[0], ci[1], ci[2], paint)
        }
        c.restore()
    }

    /** Drawable teintable, utilisable sur n'importe quelle vue. */
    class IconDrawable(val name: String, var color: Int, private val sizePx: Int, private val stroke: Float = 1.9f) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        override fun draw(canvas: Canvas) {
            rect.set(bounds)
            Icons.draw(canvas, name, rect, color, stroke, paint)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        override fun getIntrinsicWidth() = sizePx
        override fun getIntrinsicHeight() = sizePx
    }
}
