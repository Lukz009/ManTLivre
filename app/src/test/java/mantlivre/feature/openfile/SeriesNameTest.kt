package mantlivre.feature.openfile

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SeriesNameTest {

    @Test
    fun `cuts the name at the volume or chapter number`() {
        seriesNameOf("Vagabond - Volume 20 - Takehiko Inoue") shouldBe "Vagabond"
        seriesNameOf("Vagabond - Volume 21 - Takehiko Inoue") shouldBe "Vagabond"
        seriesNameOf("Berserk Vol. 3") shouldBe "Berserk"
        seriesNameOf("Berserk vol 41 (2021) (Digital)") shouldBe "Berserk"
        seriesNameOf("One Piece v100") shouldBe "One Piece"
        seriesNameOf("Monster - Capítulo 12") shouldBe "Monster"
        seriesNameOf("Monster Cap. 13") shouldBe "Monster"
        seriesNameOf("Chainsaw Man Chapter 97") shouldBe "Chainsaw Man"
        seriesNameOf("Chainsaw Man #98") shouldBe "Chainsaw Man"
        seriesNameOf("Fullmetal Alchemist 03") shouldBe "Fullmetal Alchemist"
        seriesNameOf("Dorohedoro_Tomo_5") shouldBe "Dorohedoro"
    }

    @Test
    fun `tells volumes from chapters and keeps the number as written`() {
        parseFileName("Vagabond Vol 20") shouldBe FileNameParts("Vagabond", NumberKind.VOLUME, "20")
        parseFileName("Vagabond v.20") shouldBe FileNameParts("Vagabond", NumberKind.VOLUME, "20")
        parseFileName("Vagabond Volume 03") shouldBe FileNameParts("Vagabond", NumberKind.VOLUME, "03")
        parseFileName("Dorohedoro Tomo 5") shouldBe FileNameParts("Dorohedoro", NumberKind.VOLUME, "5")
        parseFileName("Vagabond Cap 20") shouldBe FileNameParts("Vagabond", NumberKind.CHAPTER, "20")
        parseFileName("Vagabond Capítulo 20") shouldBe FileNameParts("Vagabond", NumberKind.CHAPTER, "20")
        parseFileName("Berserk ch.12.5") shouldBe FileNameParts("Berserk", NumberKind.CHAPTER, "12.5")
    }

    @Test
    fun `leaves out the author after the number`() {
        parseFileName("Vagabond - Vol. 20 - Takehiko Inoue") shouldBe
            FileNameParts("Vagabond", NumberKind.VOLUME, "20")
        parseFileName("Vagabond - Capítulo 7 - Takehiko Inoue") shouldBe
            FileNameParts("Vagabond", NumberKind.CHAPTER, "7")
    }

    @Test
    fun `a hash or a bare number could be either`() {
        parseFileName("Chainsaw Man #98") shouldBe FileNameParts("Chainsaw Man", NumberKind.UNKNOWN, "98")
        parseFileName("Fullmetal Alchemist 03") shouldBe FileNameParts("Fullmetal Alchemist", NumberKind.UNKNOWN, "03")
        parseFileName("Mob Psycho 100") shouldBe FileNameParts("Mob Psycho", NumberKind.UNKNOWN, "100")
    }

    @Test
    fun `skips release group tags`() {
        seriesNameOf("[Scans] Blame! - Vol 02") shouldBe "Blame!"
    }

    @Test
    fun `keeps numbers that are part of a word`() {
        seriesNameOf("Mob Psycho 100 v01") shouldBe "Mob Psycho 100"
        seriesNameOf("Devil vs Angel") shouldBe null
    }

    @Test
    fun `gives up without a number or a series`() {
        seriesNameOf("Vagabond") shouldBe null
        seriesNameOf("Volume 20") shouldBe null
        seriesNameOf("20") shouldBe null
    }

    @Test
    fun `compares series ignoring case and spacing`() {
        sameSeries("Vagabond", " vagabond ") shouldBe true
        sameSeries("One  Piece", "one piece") shouldBe true
        sameSeries("Vagabond", "Vagabond 2") shouldBe false
    }
}
