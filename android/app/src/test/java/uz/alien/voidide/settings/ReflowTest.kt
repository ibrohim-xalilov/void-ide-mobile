package uz.alien.voidide.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ReflowTest {

    @Test
    fun handWrappedParagraphRunsOn() {
        val text = "Permission is hereby granted, free of charge, to any person obtaining a copy\n" +
            "of this software and associated documentation files (the \"Software\"), to deal\n" +
            "in the Software without restriction."
        assertEquals(
            "Permission is hereby granted, free of charge, to any person obtaining a copy " +
                "of this software and associated documentation files (the \"Software\"), to deal " +
                "in the Software without restriction.",
            reflow(text),
        )
    }

    @Test
    fun titlesBlankLinesListsAndIndentsStay() {
        val text = "MIT License\n\nCopyright (c) 2025 Someone\n\n" +
            "The following conditions apply to the whole of this software, as follows:\n" +
            "- the notice stays\n" +
            "- the license text stays\n" +
            "and the code shown below keeps its own lines as they are written here:\n" +
            "    x = 1\n" +
            "    y = 2"
        assertEquals(text, reflow(text))
    }
}
