// Rules known to the adapter, with their messages in Polish; `m` is the original message, names in it are in '…'.
const name = (m: string, i = 0) => [...m.matchAll(/'([^']*)'/g)][i]?.[1] ?? '?';

/** values of CSS may have apostrophes in them */
const part = (m: string, r: RegExp) => r.exec(m)?.[1] ?? '?';
function atRule(m: string): string {
    const rule = '@' + part(m, /at-rule '@([\w-]+)'/i);
    if (m.startsWith('Unknown at-rule')) return `Nieznana reguła „${rule}”`;
    if (m.startsWith('Unknown descriptor')) return `Nieznana właściwość „${name(m)}” w ${rule}`;
    if (m.startsWith('Invalid value')) return `Błędna wartość „${part(m, /^Invalid value '(.*)' for descriptor/s)}” w ${rule}`;
    if (m.startsWith('Invalid prelude')) return `Błędny zapis „${part(m, /^Invalid prelude '(.*)' found/s)}” w ${rule}`;
    if (m.startsWith('Invalid @charset')) return 'Błędny zapis @charset';
    return /should not/.test(m) ? `${rule} nie przyjmuje parametrów` : `Brakuje parametru ${rule}`;
}
function property(m: string): string {
    if (m.startsWith('Unknown property')) return `Nieznana właściwość „${name(m)}”`;
    const value = part(m, /^Invalid value '(.*)' for property/s), of = part(m, /for property '([^']*)'/);
    return value ? `Błędna wartość „${value}” dla ${of}` : `Brakuje wartości dla ${of}`;
}
const KINDS: Record<string, string> = {Property: 'Właściwość', Value: 'Wartość', 'At-rule': 'Reguła', Function: 'Funkcja', Media: 'Warunek', Selector: 'Selektor', Unit: 'Jednostka'};
const baseline = (m: string) => `${KINDS[/^[\w-]+/.exec(m)?.[0] ?? ''] ?? ''} „${name(m)}” nie działa jeszcze we wszystkich przeglądarkach`;

export const messages: Record<string, (m: string) => string> = {
    'constructor-super': m => /not a constructor/.test(m) ? 'super(): klasa bazowa nie jest konstruktorem' : /duplicate/.test(m) ? 'super() wywołano drugi raz' : 'Brakuje wywołania super()',
    'css/font-family-fallbacks': m => /fallback/.test(m) ? 'Dodaj czcionki zapasowe, na końcu ogólną, np. sans-serif' : 'Na końcu dodaj ogólną czcionkę, np. sans-serif',
    'css/no-duplicate-imports': m => `Powtórzony import „${name(m)}”`,
    'css/no-duplicate-keyframe-selectors': m => `Powtórzony krok animacji „${name(m)}”`,
    'css/no-empty-blocks': () => 'Pusta reguła',
    'css/no-important': () => 'Użyte !important',
    'css/no-invalid-at-rule-placement': m => /@charset must/.test(m) ? '@charset musi być na samym początku pliku' :
        /@import must/.test(m) ? '@import musi być przed innymi regułami' : '@namespace musi być przed innymi regułami',
    'css/no-invalid-at-rules': atRule,
    'css/no-invalid-named-grid-areas': m => /at least one/.test(m) ? 'Pusty obszar siatki' : /same number/.test(m) ? 'Wiersze siatki mają różną liczbę pól' : `Obszar „${name(m)}” musi być prostokątem`,
    'css/no-invalid-properties': property,
    'css/no-unmatchable-selectors': m => `Selektor „${name(m)}” nigdy nie pasuje`,
    'css/use-baseline': baseline,
    'eqeqeq': m => `Użyj „${name(m)}” zamiast „${name(m, 1)}”`,
    'getter-return': () => 'Getter nie zwraca wartości',
    'no-async-promise-executor': () => 'Funkcja przekazana do Promise nie powinna być async',
    'no-class-assign': m => `Przypisanie do klasy „${name(m)}”`,
    'no-cond-assign': () => 'Przypisanie w warunku, może miało być porównanie',
    'no-console': () => 'Pozostawione wywołanie console',
    'no-const-assign': m => `„${name(m)}” to stała, nie można jej zmienić`,
    'no-constant-condition': () => 'Warunek ma zawsze tę samą wartość',
    'no-debugger': () => 'Pozostawiona instrukcja debugger',
    'no-dupe-args': m => `Powtórzony parametr „${name(m)}”`,
    'no-dupe-class-members': m => `Powtórzona nazwa w klasie: „${name(m)}”`,
    'no-dupe-else-if': () => 'Ten warunek był już wcześniej, gałąź nigdy się nie wykona',
    'no-dupe-keys': m => `Powtórzony klucz „${name(m)}”`,
    'no-duplicate-case': () => 'Powtórzona wartość case',
    'no-empty': () => 'Pusty blok',
    'no-empty-pattern': () => 'Pusta destrukturyzacja',
    'no-eval': () => 'eval może być niebezpieczne',
    'no-fallthrough': () => 'Brakuje break przed następnym case',
    'no-func-assign': m => `Przypisanie do funkcji „${name(m)}”`,
    'no-import-assign': m => `„${name(m)}” z importu jest tylko do odczytu`,
    'no-invalid-regexp': m => 'Błędne wyrażenie regularne: ' + m.replace(/\.$/, ''),
    'no-loss-of-precision': () => 'Liczba straci dokładność',
    'no-obj-calls': m => `„${name(m)}” nie jest funkcją`,
    'no-redeclare': m => `„${name(m)}” już zadeklarowano`,
    'no-self-assign': m => `„${name(m)}” przypisane samo do siebie`,
    'no-self-compare': () => 'Porównanie wartości z nią samą',
    'no-setter-return': () => 'Setter nie może zwracać wartości',
    'no-shadow': m => `„${name(m)}” zasłania zmienną z zewnątrz`,
    'no-sparse-arrays': () => 'Zbędny przecinek w tablicy',
    'no-this-before-super': m => `„${name(m)}” użyte przed super()`,
    'no-undef': m => `„${name(m)}” nie jest zdefiniowane`,
    'no-unreachable': () => 'Ten kod nigdy się nie wykona',
    'no-unsafe-finally': () => 'Ta instrukcja w finally zastąpi wynik try albo catch',
    'no-unsafe-negation': m => `Zaprzeczona jest tylko lewa strona „${name(m)}”`,
    'no-unsafe-optional-chaining': () => 'Wynik ?. może być undefined i spowoduje błąd',
    'no-unused-labels': () => 'Nieużywana etykieta',
    'no-unused-vars': m => /is assigned/.test(m) ? `„${name(m)}” ma wartość, ale nie jest używane` : `„${name(m)}” nie jest używane`,
    'no-useless-escape': m => `Zbędny ukośnik: ${m.slice(m.indexOf('\\')).replace(/\.$/, '')}`,
    'no-var': () => 'Użyj let albo const zamiast var',
    'prefer-const': m => `„${name(m)}” się nie zmienia, użyj const`,
    'use-isnan': m => /switch|case|indexOf|method/.test(m) ? 'NaN nie jest równe niczemu, użyj Number.isNaN()' : 'Porównanie z NaN zawsze da false, użyj Number.isNaN()',
    'valid-typeof': () => 'typeof nigdy nie zwraca takiej wartości',
};
