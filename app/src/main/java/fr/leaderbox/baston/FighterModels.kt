package fr.leaderbox.baston

import android.graphics.Color

enum class Team {
    HERO,
    VILLAIN
}

enum class FighterId {
    GREG,
    CHRISTOPHE,
    STEPH,
    SIMONS,
    GUIGUI
}

enum class GameScreen {
    MENU,
    SELECT,
    FIGHT,
    MATCH_END
}

enum class GameMode {
    STORY,
    VERSUS
}

enum class TelegraphType {
    NONE,
    GUIGUI_PROUT,
    SIMONS_APERO,
    GREG_FURIE,
    CHRISTOPHE_BLAGUE,
    STEPH_BLACKOUT
}

data class FighterSpec(
    val id: FighterId,
    val name: String,
    val team: Team,
    val title: String,
    val styleLabel: String,
    val specialName: String,
    val specialDesc: String,
    val counterButtonLabel: String,
    val counterSpeechLine: String,
    val maxHp: Float,
    val moveSpeed: Float,
    val attackPower: Float,
    val scaleX: Float,
    val scaleY: Float,
    val shirtColor: Int,
    val pantsColor: Int,
    val accentColor: Int,
    val headDrawableId: Int,
    val catchphrases: List<String>
)

object FighterRoster {
    val all: List<FighterSpec> = listOf(
        FighterSpec(
            id = FighterId.GREG,
            name = "GREG",
            team = Team.HERO,
            title = "La Furie Sèche",
            styleLabel = "Hyper-Armor • Enchaînement Furieux",
            specialName = "FURIE INARRÊTABLE",
            specialDesc = "Ne s'arrête pas quand on le frappe !",
            counterButtonLabel = "PALETTE EUROPE !",
            counterSpeechLine = "J'ai vu une palette Europe !",
            maxHp = 1050f,
            moveSpeed = 520f,
            attackPower = 92f,
            scaleX = 0.90f,
            scaleY = 0.88f,
            shirtColor = Color.rgb(92, 98, 106),
            pantsColor = Color.rgb(42, 54, 72),
            accentColor = Color.rgb(255, 87, 34),
            headDrawableId = R.drawable.head_greg,
            catchphrases = listOf(
                "Je vais tout faire péter !",
                "Elle est où ma batterie ?",
                "L'entretien annuel ne sert à rien !"
            )
        ),
        FighterSpec(
            id = FighterId.CHRISTOPHE,
            name = "CHRISTOPHE",
            team = Team.HERO,
            title = "Le Karatéka Blagueur",
            styleLabel = "Kata • Blagues Somnifères",
            specialName = "KATA BLAGUE D'ENNUI",
            specialDesc = "Endort l'adversaire par l'ennui !",
            counterButtonLabel = "TU ES LE MEILLEUR !",
            counterSpeechLine = "Tu es le meilleur !",
            maxHp = 1150f,
            moveSpeed = 410f,
            attackPower = 86f,
            scaleX = 1.06f,
            scaleY = 1.12f,
            shirtColor = Color.rgb(46, 139, 87),
            pantsColor = Color.rgb(245, 245, 245),
            accentColor = Color.rgb(76, 175, 80),
            headDrawableId = R.drawable.head_christophe,
            catchphrases = listOf(
                "J'ai une blague, tu veux que je te la raconte ?",
                "Quel point commun entre une chaise et un arbre ? Aucun, un arbre ça pousse.",
                "Que dit une imprimante dans l'eau ? J'ai plus d'encre.",
                "Pourquoi les plongeurs plongent en arrière ? Sinon ils tombent dans le bateau.",
                "Qu'est-ce qui est jaune et qui attend ? Jonathan.",
                "Que fait une fraise sur un cheval ? Tagada."
            )
        ),
        FighterSpec(
            id = FighterId.STEPH,
            name = "STEPH",
            team = Team.HERO,
            title = "Robinson Technicien",
            styleLabel = "Boxe Thaï • Coupure Électrique",
            specialName = "COUPURE DE COURANT",
            specialDesc = "Plonge l'arène dans le noir et frappe !",
            counterButtonLabel = "SLACK : GOBELET !",
            counterSpeechLine = "Tu as reçu un Slack, il y a un gobelet à jeter !",
            maxHp = 1100f,
            moveSpeed = 475f,
            attackPower = 96f,
            scaleX = 0.98f,
            scaleY = 1.02f,
            shirtColor = Color.rgb(168, 126, 78),
            pantsColor = Color.rgb(78, 92, 62),
            accentColor = Color.rgb(255, 214, 0),
            headDrawableId = R.drawable.head_steph,
            catchphrases = listOf(
                "C'est pas dans mon planning.",
                "Qui a encore touché au disjoncteur ?",
                "Boxe thaï façon île déserte !"
            )
        ),
        FighterSpec(
            id = FighterId.SIMONS,
            name = "SIMONS",
            team = Team.VILLAIN,
            title = "Double Bouteille",
            styleLabel = "Rouge & Whisky • Jauge Apéro",
            specialName = "TOURNÉE GÉNÉRALE",
            specialDesc = "Rafale de cacahuètes & coups de bouteilles",
            counterButtonLabel = "L'APÉRO EST FINI !",
            counterSpeechLine = "L'apéro est fini, pose ces bouteilles !",
            maxHp = 1150f,
            moveSpeed = 435f,
            attackPower = 94f,
            scaleX = 1.00f,
            scaleY = 1.02f,
            shirtColor = Color.rgb(95, 102, 110),
            pantsColor = Color.rgb(38, 42, 48),
            accentColor = Color.rgb(183, 28, 28),
            headDrawableId = R.drawable.head_simons,
            catchphrases = listOf(
                "Quelqu'un a une cacahuète ?",
                "J'ai soif !",
                "Un verre de rouge ou un whisky ?"
            )
        ),
        FighterSpec(
            id = FighterId.GUIGUI,
            name = "GUIGUI",
            team = Team.VILLAIN,
            title = "Le Colosse Pizza",
            styleLabel = "Poids Lourd • Méga Prout",
            specialName = "MÉGA PROUT",
            specialDesc = "Gargouillis terrible et nuage toxique !",
            counterButtonLabel = "METTRE LE MASQUE !",
            counterSpeechLine = "Vite, je mets le masque !",
            maxHp = 1350f,
            moveSpeed = 350f,
            attackPower = 112f,
            scaleX = 1.36f,
            scaleY = 1.05f,
            shirtColor = Color.rgb(55, 62, 70),
            pantsColor = Color.rgb(33, 37, 43),
            accentColor = Color.rgb(139, 195, 74),
            headDrawableId = R.drawable.head_guigui,
            catchphrases = listOf(
                "J'ai faim !",
                "Y'a pas une autre part de pizza ?",
                "Oups... mon ventre gargouille !"
            )
        )
    )

    fun byId(id: FighterId): FighterSpec = all.first { it.id == id }
    fun heroes(): List<FighterSpec> = all.filter { it.team == Team.HERO }
}

class FighterState(
    val spec: FighterSpec,
    var x: Float,
    var facingRight: Boolean
) {
    var hp: Float = spec.maxHp
    var displayHp: Float = spec.maxHp
    var specialCharge: Float = 35f // 0..100
    var aperoGauge: Float = 0f     // Simons special drunkenness meter 0..100

    var vx: Float = 0f
    var animTime: Float = 0f
    var attackTimer: Float = 0f
    var attackCooldown: Float = 0f
    var comboStep: Int = 0
    var hitAppliedThisSwing: Boolean = false

    var isGuarding: Boolean = false
    var hurtTimer: Float = 0f
    var stunTimer: Float = 0f
    var sleepTimer: Float = 0f      // Induced by Christophe's dad jokes!
    var hyperArmorTimer: Float = 0f // Greg's unstoppable fury!
    var maskTimer: Float = 0f       // Wearing protective mask against GuiGui's fart!

    var telegraphType: TelegraphType = TelegraphType.NONE
    var telegraphTimer: Float = 0f
    var telegraphMax: Float = 1.35f

    var specialActiveTimer: Float = 0f
    var flashWhiteTimer: Float = 0f

    fun reset(startX: Float, faceRight: Boolean) {
        x = startX
        facingRight = faceRight
        hp = spec.maxHp
        displayHp = spec.maxHp
        specialCharge = 35f
        aperoGauge = 0f
        vx = 0f
        animTime = 0f
        attackTimer = 0f
        attackCooldown = 0f
        comboStep = 0
        hitAppliedThisSwing = false
        isGuarding = false
        hurtTimer = 0f
        stunTimer = 0f
        sleepTimer = 0f
        hyperArmorTimer = 0f
        maskTimer = 0f
        telegraphType = TelegraphType.NONE
        telegraphTimer = 0f
        specialActiveTimer = 0f
        flashWhiteTimer = 0f
    }
}

data class SpeechBubble(
    val speaker: FighterState,
    val text: String,
    var timeLeft: Float,
    val maxTime: Float,
    val isJoke: Boolean = false
)

data class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    var color: Int,
    var alpha: Int,
    var life: Float,
    var maxLife: Float,
    val isGas: Boolean = false
)

data class FloatingText(
    var x: Float,
    var y: Float,
    var vy: Float,
    val text: String,
    val color: Int,
    var life: Float,
    val maxLife: Float,
    val scale: Float = 1f
)

data class Projectile(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val owner: FighterState,
    val damage: Float,
    val label: String,
    val color: Int,
    var active: Boolean = true
)
