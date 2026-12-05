package app.jotfile.notes.editor

import kotlin.random.Random

val WelcomeNote = """
# Welcome to Jotfile

Simple notes, saved as **files you own**. Type *anything* and the styling appears as you go.

## Try these

- Bullet one
- Bullet two with `inline code`
- [ ] A checkbox
- [x] A done checkbox

> A quote, dimmed a little.

1. First
2. Second

A [link](https://example.com), ~~strikethrough~~, and snake_case_words stay plain.

```
code blocks keep *stars* as they are
```

---
""".trimIndent() + "\n"

/** A repeatable test note of about [words] words with a realistic mix of Markdown. */
fun longNote(words: Int = 10_000): String {
    val vocab = ("the quick brown fox jumps over a lazy dog while notes grow longer and writing keeps flowing " +
        "through morning coffee quiet rooms small ideas plans lists drafts people places things to remember later").split(' ')
    val rnd = Random(42)
    val sb = StringBuilder("# Stress test note\n\n")
    var count = 0
    var section = 1
    while (count < words) {
        sb.append("## Section ").append(section++).append("\n\n")
        repeat(3) {
            val len = 40 + rnd.nextInt(60)
            repeat(len) { i ->
                val w = vocab[rnd.nextInt(vocab.size)]
                when (rnd.nextInt(40)) {
                    0 -> sb.append("**").append(w).append("**")
                    1 -> sb.append('*').append(w).append('*')
                    2 -> sb.append('`').append(w).append('`')
                    3 -> sb.append('[').append(w).append("](https://example.com/").append(w).append(')')
                    else -> sb.append(w)
                }
                sb.append(if (i == len - 1) "" else " ")
                count++
            }
            sb.append("\n\n")
        }
        sb.append("- [ ] ").append(vocab[rnd.nextInt(vocab.size)]).append(" task\n- [x] ").append(vocab[rnd.nextInt(vocab.size)])
            .append(" done\n- plain item\n\n> ").append(vocab[rnd.nextInt(vocab.size)]).append(" quoted words\n\n")
        count += 12
    }
    return sb.toString()
}
