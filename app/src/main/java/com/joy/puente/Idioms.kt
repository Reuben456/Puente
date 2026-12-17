package com.joy.puente

/**
 * A small offline phrasebook of idioms and set phrases that word-for-word engines get wrong.
 *
 * Each entry has a plain-meaning paraphrase in the *source* language (fed to the literal engine
 * so it translates the meaning instead of the words) and a natural equivalent in the *target*
 * language (given to the LLM as a hint and shown to the user as a note).
 */
data class Idiom(val phrase: String, val plain: String, val equivalent: String)

data class IdiomHit(val idiom: Idiom, val source: Lang)

object Idioms {
    private val en = listOf(
        Idiom("raining cats and dogs", "raining very heavily", "lloviendo a cántaros"),
        Idiom("break a leg", "good luck", "¡mucha suerte!"),
        Idiom("piece of cake", "very easy", "pan comido"),
        Idiom("under the weather", "a little sick", "pachucho / indispuesto"),
        Idiom("cost an arm and a leg", "be very expensive", "costar un ojo de la cara"),
        Idiom("costs an arm and a leg", "is very expensive", "cuesta un ojo de la cara"),
        Idiom("hit the sack", "go to bed", "irse a dormir"),
        Idiom("hit the hay", "go to bed", "irse a dormir"),
        Idiom("spill the beans", "reveal the secret", "irse de la lengua / soltar la sopa"),
        Idiom("let the cat out of the bag", "reveal the secret", "descubrir el pastel"),
        Idiom("kill two birds with one stone", "solve two problems at once", "matar dos pájaros de un tiro"),
        Idiom("once in a blue moon", "very rarely", "de higos a brevas / muy de vez en cuando"),
        Idiom("pull your leg", "joke with you", "tomarte el pelo"),
        Idiom("pulling my leg", "joking with me", "tomándome el pelo"),
        Idiom("pulling your leg", "joking with you", "tomándote el pelo"),
        Idiom("call it a day", "stop working for today", "dar por terminado el día"),
        Idiom("the ball is in your court", "it is your decision now", "la pelota está en tu tejado"),
        Idiom("beat around the bush", "avoid the main topic", "andarse por las ramas"),
        Idiom("beating around the bush", "avoiding the main topic", "andándose por las ramas"),
        Idiom("bite the bullet", "accept something difficult", "hacer de tripas corazón"),
        Idiom("cut corners", "do something cheaply or carelessly", "hacer las cosas a medias"),
        Idiom("get cold feet", "become nervous and hesitate", "echarse para atrás"),
        Idiom("got cold feet", "became nervous and hesitated", "se echó para atrás"),
        Idiom("in hot water", "in trouble", "en apuros / metido en un lío"),
        Idiom("on the same page", "in agreement", "en la misma onda / de acuerdo"),
        Idiom("no big deal", "not important", "no es para tanto"),
        Idiom("my bad", "my mistake", "culpa mía"),
        Idiom("what's up", "how are you", "¿qué tal? / ¿qué onda?"),
        Idiom("how's it going", "how are you", "¿qué tal?"),
        Idiom("hang out", "spend time together", "pasar el rato / quedar"),
        Idiom("i'm starving", "I'm very hungry", "me muero de hambre"),
        Idiom("it's not my cup of tea", "I don't like it much", "no es lo mío"),
        Idiom("not my cup of tea", "not something I like", "no es lo mío"),
        Idiom("sleep on it", "think about it overnight", "consultarlo con la almohada"),
        Idiom("speak of the devil", "the person we were talking about is here", "hablando del rey de Roma"),
        Idiom("when pigs fly", "never", "cuando las ranas críen pelo"),
        Idiom("take it easy", "relax", "tómatelo con calma"),
        Idiom("keep an eye on", "watch", "echar un ojo a / vigilar"),
        Idiom("out of the blue", "unexpectedly", "de repente / de la nada"),
        Idiom("get the hang of", "learn how to do", "agarrarle la onda a / pillarle el truco a"),
        Idiom("rain check", "do it another time", "dejarlo para otra ocasión"),
        Idiom("you're welcome", "you're welcome", "de nada"),
        Idiom("bless you", "bless you", "¡salud!"),
        Idiom("cheers", "cheers", "¡salud!"),
        Idiom("you've got this", "you can do it", "¡tú puedes!"),
        Idiom("you got this", "you can do it", "¡tú puedes!"),
        Idiom("never mind", "forget it", "no importa / olvídalo"),
        Idiom("for real", "seriously", "¿en serio?"),
        Idiom("i'm down", "I agree to do it", "me apunto"),
        Idiom("count me in", "I will join", "cuenta conmigo"),
        Idiom("no worries", "it is fine", "no te preocupes"),
        Idiom("long time no see", "it has been a long time since we met", "¡cuánto tiempo!"),
        Idiom("make up your mind", "decide", "decídete"),
        Idiom("figure it out", "solve it", "resolverlo"),
    )

    private val es = listOf(
        Idiom("tomar el pelo", "engañar en broma", "to pull someone's leg"),
        Idiom("tomando el pelo", "engañando en broma", "pulling someone's leg"),
        Idiom("estar en las nubes", "estar distraído", "to have one's head in the clouds"),
        Idiom("está en las nubes", "está distraído", "has their head in the clouds"),
        Idiom("estoy en las nubes", "estoy distraído", "my head is in the clouds"),
        Idiom("ponerse las pilas", "esforzarse más", "to get one's act together"),
        Idiom("ponte las pilas", "esfuérzate más", "get your act together / step it up"),
        Idiom("no tener pelos en la lengua", "hablar con total franqueza", "to not mince words"),
        Idiom("no tiene pelos en la lengua", "habla con total franqueza", "doesn't mince words"),
        Idiom("costar un ojo de la cara", "ser muy caro", "to cost an arm and a leg"),
        Idiom("cuesta un ojo de la cara", "es muy caro", "costs an arm and a leg"),
        Idiom("estar como una cabra", "estar loco", "to be nuts"),
        Idiom("está como una cabra", "está loco", "is completely nuts"),
        Idiom("pan comido", "muy fácil", "a piece of cake"),
        Idiom("meter la pata", "cometer un error", "to put one's foot in it / mess up"),
        Idiom("metí la pata", "cometí un error", "I messed up"),
        Idiom("dar en el clavo", "acertar", "to hit the nail on the head"),
        Idiom("diste en el clavo", "acertaste", "you hit the nail on the head"),
        Idiom("echar una mano", "ayudar", "to give a hand"),
        Idiom("me echas una mano", "me ayudas", "can you give me a hand"),
        Idiom("estar hasta las narices", "estar harto", "to be fed up"),
        Idiom("estoy hasta las narices", "estoy harto", "I'm fed up"),
        Idiom("estar frito", "estar en problemas", "to be done for"),
        Idiom("estoy frito", "estoy en problemas", "I'm toast"),
        Idiom("no pasa nada", "no hay problema", "no worries / it's fine"),
        Idiom("qué onda", "cómo estás", "what's up"),
        Idiom("qué pasa", "cómo estás", "what's up"),
        Idiom("qué tal", "cómo estás", "how's it going"),
        Idiom("vale la pena", "merece el esfuerzo", "it's worth it"),
        Idiom("tener mala leche", "tener mal carácter", "to be mean-spirited / in a foul mood"),
        Idiom("tiene mala leche", "tiene mal carácter", "is mean-spirited"),
        Idiom("ser pan comido", "ser muy fácil", "to be a piece of cake"),
        Idiom("a otra cosa, mariposa", "cambiemos de tema", "moving on"),
        Idiom("cuando las ranas críen pelo", "nunca", "when pigs fly"),
        Idiom("hablando del rey de roma", "justo hablábamos de esa persona", "speak of the devil"),
        Idiom("consultarlo con la almohada", "pensarlo durante la noche", "to sleep on it"),
        Idiom("estar en la luna", "estar distraído", "to be daydreaming"),
        Idiom("tirar la toalla", "rendirse", "to throw in the towel"),
        Idiom("buen provecho", "disfruta la comida", "enjoy your meal"),
        Idiom("¡qué padre!", "¡qué bueno!", "how cool!"),
        Idiom("qué padre", "qué bueno", "how cool"),
        Idiom("qué guay", "qué bueno", "how cool"),
        Idiom("me importa un pepino", "no me importa nada", "I couldn't care less"),
        Idiom("no me da la gana", "no quiero", "I don't feel like it"),
        Idiom("estar de mala uva", "estar de mal humor", "to be in a bad mood"),
        Idiom("estoy de mala uva", "estoy de mal humor", "I'm in a bad mood"),
        Idiom("¡tú puedes!", "tú eres capaz", "you've got this!"),
        Idiom("tú puedes", "tú eres capaz", "you've got this"),
        Idiom("me apunto", "quiero participar", "I'm in"),
        Idiom("cuánto tiempo", "hace mucho que no nos vemos", "long time no see"),
        Idiom("ni modo", "no hay nada que hacer", "oh well"),
        Idiom("dale", "de acuerdo", "okay / go for it"),
        Idiom("cuidado con el perro", "atención, perro peligroso", "beware of the dog"),
        Idiom("se busca", "buscamos", "wanted"),
        Idiom("ojo", "cuidado", "watch out"),
    )

    fun find(text: String, source: Lang): List<IdiomHit> {
        val norm = normalize(text)
        val list = if (source == Lang.EN) en else es
        val hits = list.filter { containsPhrase(norm, normalize(it.phrase)) }
        // Prefer the longest match when phrases overlap ("costs an arm and a leg" vs "cost an arm...").
        return hits.filter { a -> hits.none { b -> b !== a && normalize(b.phrase).contains(normalize(a.phrase)) } }
            .map { IdiomHit(it, source) }
    }

    /** Replaces idioms with their plain-meaning paraphrase so a word-for-word engine gets the sense right. */
    /** If the whole text is just one known idiom, return its natural equivalent directly. */
    fun wholePhrase(text: String, hits: List<IdiomHit>): String? {
        val bare = normalize(text).replace(Regex("[^\\p{L}\\s']"), "").trim()
        val h = hits.firstOrNull { normalize(it.idiom.phrase).replace(Regex("[^\\p{L}\\s']"), "").trim() == bare } ?: return null
        return h.idiom.equivalent.substringBefore(" / ").replaceFirstChar { it.uppercase() }
    }

    fun paraphrase(text: String, hits: List<IdiomHit>): String {
        var out = text
        for (h in hits) {
            val regex = Regex("(?i)\\b" + Regex.escape(h.idiom.phrase.trim('¡', '!', '?', '¿')) + "\\b")
            out = regex.replace(out, h.idiom.plain.trim('¡', '!', '?', '¿'))
        }
        return out
    }

    private fun normalize(s: String) = s.lowercase().replace('’', '\'').replace(Regex("\\s+"), " ")

    private fun containsPhrase(text: String, phrase: String): Boolean {
        val p = phrase.trim('¡', '!', '?', '¿', ' ')
        return Regex("(^|[^\\p{L}])" + Regex.escape(p) + "($|[^\\p{L}])").containsMatchIn(text)
    }
}
