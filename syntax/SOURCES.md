# Dokumentacja wykorzystana przy aktualizacji

Sprawdzono 2026-09-19. Poniższe dokumenty wyznaczają kierunek aktualizacji reguł leksykalnych; nie są deklaracją pełnej implementacji ich gramatyk. Przykłady testowe w paczce są przygotowane dla tego zadania.

- [jEdit — SPAN](https://www.jedit.org/users-guide/mode-rule-span.html) i [SPAN_REGEXP](https://www.jedit.org/users-guide/mode-rule-span-regexp.html): delegowanie, dopasowania i delimitery.
- [ECMA-262, wydanie 2026](https://ecma-international.org/publications-and-standards/standards/ecma-262/): punkt odniesienia dla JavaScript.
- [TypeScript 6.0](https://www.typescriptlang.org/docs/handbook/release-notes/typescript-6-0.html), [typy](https://www.typescriptlang.org/docs/handbook/2/everyday-types.html), [JSX](https://www.typescriptlang.org/docs/handbook/jsx.html).
- [Python 3.14 — lexical analysis](https://docs.python.org/3/reference/lexical_analysis.html): prefiksy, literały, f/t-strings i słowa kontekstowe.
- [Rust Reference — tokens](https://doc.rust-lang.org/reference/tokens.html).
- [Kotlin — keywords and operators](https://kotlinlang.org/docs/keyword-reference.html).
- [Swift — lexical structure](https://docs.swift.org/latest/documentation/the-swift-programming-language/lexicalstructure/): strona referencyjna; pobieranie treści przez narzędzie było ograniczone, dlatego nie deklarujemy weryfikacji całej gramatyki Swift.
- [Go specification](https://go.dev/ref/spec).
- [TOML 1.1.0](https://toml.io/en/v1.1.0).
- [GraphQL, September 2025](https://spec.graphql.org/September2025/).
- [Dockerfile reference](https://docs.docker.com/reference/dockerfile/).
- [Terraform configuration syntax](https://developer.hashicorp.com/terraform/language/syntax/configuration).
- [Nushell — types, operators, strings](https://www.nushell.sh/lang-guide/) (2026-12, tryb `nushell` z wydania 1.0.0).
- [YAML 1.2.2](https://yaml.org/spec/1.2.2/).
- [JSON — RFC 8259](https://www.rfc-editor.org/rfc/rfc8259).
- [WHATWG HTML — script](https://html.spec.whatwg.org/multipage/scripting.html#the-script-element).
- [W3C CSS Nesting](https://www.w3.org/TR/css-nesting-1/): dokument modułu CSS, nie dowód wsparcia każdej funkcji przez wszystkie przeglądarki.
- [C# keywords](https://learn.microsoft.com/en-us/dotnet/csharp/language-reference/keywords/).
- [Dart keywords](https://dart.dev/language/keywords).
- [PHP keywords](https://www.php.net/manual/en/reserved.keywords.php).
- [CommonMark 0.31.2 — fenced code blocks](https://spec.commonmark.org/0.31.2/#fenced-code-blocks).
- Nowe tryby 2026-12 (SYN1): [R language definition](https://cran.r-project.org/doc/manuals/r-release/R-lang.html), [SQLite SQL](https://www.sqlite.org/lang.html) i [PostgreSQL keywords](https://www.postgresql.org/docs/current/sql-keywords-appendix.html) (ogólny SQL), [Sass/SCSS](https://sass-lang.com/documentation/syntax/), [Less](https://lesscss.org/features/), [Vue SFC](https://vuejs.org/api/sfc-syntax.html), [Svelte](https://svelte.dev/docs/svelte/basic-markup), [Handlebars](https://handlebarsjs.com/guide/expressions.html), [Jinja](https://jinja.palletsprojects.com/en/stable/templates/), [Twig](https://twig.symfony.com/doc/3.x/templates.html), [Liquid](https://shopify.github.io/liquid/), [Elixir](https://hexdocs.pm/elixir/syntax-reference.html), [Zig](https://ziglang.org/documentation/master/), [Nim manual](https://nim-lang.org/docs/manual.html), [Julia](https://docs.julialang.org/en/v1/base/base/#Keywords), [F#](https://learn.microsoft.com/en-us/dotnet/fsharp/language-reference/keyword-reference), [OCaml](https://ocaml.org/manual/latest/lex.html), [GLSL 4.60](https://registry.khronos.org/OpenGL/specs/gl/GLSLangSpec.4.60.html), [WGSL](https://www.w3.org/TR/WGSL/), [CUDA C++](https://docs.nvidia.com/cuda/cuda-c-programming-guide/), [nginx directives](https://nginx.org/en/docs/dirindex.html), [Protocol Buffers](https://protobuf.dev/reference/protobuf/proto3-spec/), [Nix](https://nix.dev/manual/nix/stable/language/), [fish](https://fishshell.com/docs/current/language.html), [Solidity](https://docs.soliditylang.org/en/latest/grammar.html), [Elm](https://elm-lang.org/docs/syntax), [AsciiDoc](https://docs.asciidoctor.org/asciidoc/latest/syntax-quick-reference/), [Mermaid](https://mermaid.js.org/intro/syntax-reference.html).
- [ISO/IEC 9899:2024 — C](https://www.iso.org/standard/82075.html): identyfikacja aktualnego opublikowanego standardu, bez dostępu do jego płatnej pełnej treści.

Nie wszystkie wersje języków mają nowy zestaw tokenów: zmiany typowania, bibliotek czy zachowania kompilatora nie wymagają osobnej reguły kolorowania. Ograniczenia konkretnej implementacji opisuje README_PL.md.
