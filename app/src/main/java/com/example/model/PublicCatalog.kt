package com.example.model

import androidx.annotation.DrawableRes
import com.example.R

data class GalleryPhoto(
    val id: String,
    @DrawableRes val drawableRes: Int,
    val title: String,
    val subtitle: String,
    val categoryTag: String
)

data class PublicCategoryInfo(
    val name: String,
    val ageRange: String,
    val scheduleInfo: String,
    val highlight: String,
    @DrawableRes val drawableRes: Int
)

data class SponsorInfo(
    val name: String,
    val phone: String,
    val category: String
)

data class FaqItem(
    val question: String,
    val answer: String
)

/**
 * Verified institutional catalog extracted strictly from Sports Athletic Lambayeque's
 * official crest, flyers, and player photos provided by the user.
 */
object PublicCatalog {
    const val ACADEMY_NAME = "ESCUELA DE BÁSQUETBOL SPORTS ATHLETIC LAMBAYEQUE"
    const val SHORT_NAME = "Sports Athletic Lambayeque"
    const val MOTTO = "FORMAMOS PERSONAS, VIVIMOS BASKETBALL"
    const val SUB_MOTTO = "Mejora tu juego, haz nuevos amigos y sé parte de nuestra familia"
    const val WHATSAPP_NUMBER_DISPLAY = "934 349 867"
    const val WHATSAPP_NUMBER_E164 = "51934349867"
    const val SECONDARY_PHONE_DISPLAY = "961 832 169"
    const val INSTAGRAM_HANDLE = "@sports.athleticlambayeque"
    const val VENUE_NAME = "Coliseo Deportivo I.E. N° 10104 Juan Fanning García"
    const val VENUE_CITY = "Lambayeque, Perú"
    const val TRAINING_DAYS = "Lunes, Miércoles y Viernes (Turnos mañana y tarde)"

    val programIncludes = listOf(
        "Entrenadores calificados",
        "Desarrollo de habilidades técnicas y entrenamiento formativo",
        "Formación y condición física",
        "Entrenamiento mental y competitivo",
        "Atención nutricional",
        "Dinámicas de psicología y valores",
        "Trabajo en equipo y desarrollo social"
    )

    val categories = listOf(
        PublicCategoryInfo(
            name = "Baby-Basket",
            ageRange = "6 a 10 años",
            scheduleInfo = "Lunes, Miércoles y Viernes · Consultar turno con secretaría",
            highlight = "Iniciación lúdica, coordinación motriz y fundamentos básicos.",
            drawableRes = R.drawable.img_flyer_auspiciadores
        ),
        PublicCategoryInfo(
            name = "Mini-Basket",
            ageRange = "10 a 12 años",
            scheduleInfo = "Lunes, Miércoles y Viernes · Consultar turno con secretaría",
            highlight = "Control de balón, pases, lanzamientos y juego en equipo.",
            drawableRes = R.drawable.img_flyer_categorias
        ),
        PublicCategoryInfo(
            name = "Infantiles",
            ageRange = "13 a 14 años",
            scheduleInfo = "Lunes, Miércoles y Viernes · 6:00 p. m. a 7:00 p. m.",
            highlight = "Técnica individual, lectura táctica y competencia formativa.",
            drawableRes = R.drawable.img_categoria_infantiles
        ),
        PublicCategoryInfo(
            name = "Cadetes",
            ageRange = "15 a 17 años",
            scheduleInfo = "Lunes, Miércoles y Viernes · 6:00 p. m. a 7:00 p. m. / 8:00 p. m. a 9:00 p. m.",
            highlight = "Intensidad defensiva, sistemas ofensivos y preparación de torneo.",
            drawableRes = R.drawable.img_categoria_cadetes
        ),
        PublicCategoryInfo(
            name = "U21 - U23",
            ageRange = "18 a 23 años",
            scheduleInfo = "Lunes, Miércoles y Viernes · Consultar horario vigente",
            highlight = "Alto rendimiento, acondicionamiento físico y competencia juvenil.",
            drawableRes = R.drawable.img_flyer_equipo_grupal
        )
    )

    val sponsors = listOf(
        SponsorInfo("ViveHogar Lambayeque", "997 066 635", "Auspiciador Oficial"),
        SponsorInfo("El Barrio Burgers", "916 553 875", "Auspiciador Oficial"),
        SponsorInfo("Barber in da Club", "931 714 402", "Auspiciador Oficial"),
        SponsorInfo("Ekam Centro de Fisioterapia", "963 835 482", "Fisioterapia Deportiva")
    )

    val galleryPhotos = listOf(
        GalleryPhoto(
            id = "team_group",
            drawableRes = R.drawable.img_flyer_equipo_grupal,
            title = "Familia Sports Athletic Lambayeque",
            subtitle = "Plantel completo junto al comando técnico en entrenamiento.",
            categoryTag = "Equipo"
        ),
        GalleryPhoto(
            id = "infantiles_action",
            drawableRes = R.drawable.img_categoria_infantiles,
            title = "Categoría Infantiles (13 a 14 años)",
            subtitle = "Jugadores en acción en cancha · Lunes, Miércoles y Viernes 6:00 p. m. - 7:00 p. m.",
            categoryTag = "Infantiles"
        ),
        GalleryPhoto(
            id = "cadetes_action",
            drawableRes = R.drawable.img_categoria_cadetes,
            title = "Categoría Cadetes (15 a 17 años)",
            subtitle = "Definición al aro en competencia · Lunes, Miércoles y Viernes.",
            categoryTag = "Cadetes"
        ),
        GalleryPhoto(
            id = "trilce_group_1",
            drawableRes = R.drawable.img_jugadores_certificados_1,
            title = "I Cuadrangular Basket Trilce 2024",
            subtitle = "Jugadores Sub 14 con sus certificados de participación destacada en Chiclayo.",
            categoryTag = "Torneos"
        ),
        GalleryPhoto(
            id = "trilce_mauricio",
            drawableRes = R.drawable.img_jugador_certificado_mauricio,
            title = "Reconocimiento Sub 14 - Trilce 2024",
            subtitle = "Jugador con certificado oficial del I Cuadrangular Basket Trilce 2024.",
            categoryTag = "Torneos"
        ),
        GalleryPhoto(
            id = "trilce_group_2",
            drawableRes = R.drawable.img_jugadores_certificados_2,
            title = "Delegación Sub 14 - Certificados",
            subtitle = "Orgullo y compromiso deportivo de nuestros atletas en torneo regional.",
            categoryTag = "Torneos"
        ),
        GalleryPhoto(
            id = "flyer_categorias",
            drawableRes = R.drawable.img_flyer_categorias,
            title = "Charla técnica y juego en equipo",
            subtitle = "Categorías Baby-Basket, Mini-Basket, Infantiles, Cadetes y U21-U23.",
            categoryTag = "Entrenamiento"
        ),
        GalleryPhoto(
            id = "flyer_auspiciadores",
            drawableRes = R.drawable.img_flyer_auspiciadores,
            title = "Formación integral y auspiciadores",
            subtitle = "Trabajo técnico con niños y respaldo de nuestros auspiciadores en Lambayeque.",
            categoryTag = "Academia"
        ),
        GalleryPhoto(
            id = "flyer_inscripciones",
            drawableRes = R.drawable.img_flyer_inscripciones,
            title = "Inscripciones abiertas · Sede Juan Fanning",
            subtitle = "Coliseo Deportivo I.E. N° 10104 Juan Fanning García · Informes al 934 349 867.",
            categoryTag = "Inscripciones"
        )
    )

    val faqs = listOf(
        FaqItem(
            question = "¿Dónde se realizan los entrenamientos?",
            answer = "En el Coliseo Deportivo I.E. N° 10104 Juan Fanning García, en Lambayeque."
        ),
        FaqItem(
            question = "¿Qué días entrena la escuela?",
            answer = "Los días lunes, miércoles y viernes, en turnos de mañana y tarde según categoría."
        ),
        FaqItem(
            question = "¿Cómo me inscribo o solicito información?",
            answer = "Puedes enviar tu solicitud desde la sección Inscripciones de esta app o escribirnos por WhatsApp al 934 349 867."
        ),
        FaqItem(
            question = "¿Cómo accedo al portal privado de alumno o profesor?",
            answer = "La administración de Sports Athletic crea tu invitación institucional y te entrega un código único para activar tu acceso con Google Sign-In."
        )
    )
}
