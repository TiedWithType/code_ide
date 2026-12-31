package com.code.ide.preview

/** MD-VIEW: popularne krótkie nazwy emoji z GitHuba (`:rocket:`) dla [Markdown]; nieznana nazwa zostaje w tekście. */
internal object Emoji {
    private val names: Map<String, String> by lazy { TEXT.split(' ').chunked(2).associate { it[0] to it[1] } }

    operator fun get(name: String): String? = names[name]

    private const val TEXT = "smile 😄 smiley 😃 grinning 😀 grin 😁 laughing 😆 satisfied 😆 joy 😂 rofl 🤣 sweat_smile 😅 blush 😊 " +
        "innocent 😇 wink 😉 relaxed ☺️ yum 😋 relieved 😌 heart_eyes 😍 sunglasses 😎 smirk 😏 neutral_face 😐 expressionless 😑 " +
        "unamused 😒 sweat 😓 pensive 😔 confused 😕 kissing_heart 😘 stuck_out_tongue 😛 stuck_out_tongue_winking_eye 😜 disappointed 😞 worried 😟 angry 😠 " +
        "rage 😡 cry 😢 persevere 😣 triumph 😤 frowning 😦 anguished 😧 fearful 😨 weary 😩 sleepy 😪 tired_face 😫 " +
        "sob 😭 open_mouth 😮 hushed 😯 cold_sweat 😰 scream 😱 astonished 😲 flushed 😳 sleeping 😴 dizzy_face 😵 no_mouth 😶 " +
        "mask 😷 thinking 🤔 hugs 🤗 roll_eyes 🙄 upside_down_face 🙃 nerd_face 🤓 exploding_head 🤯 partying_face 🥳 pleading_face 🥺 shrug 🤷 " +
        "facepalm 🤦 " +
        "smiling_imp 😈 imp 👿 skull 💀 ghost 👻 alien 👽 robot 🤖 poop 💩 hankey 💩 clown_face 🤡 cat 🐱 " +
        "dog 🐶 mouse 🐭 fox_face 🦊 bear 🐻 panda_face 🐼 penguin 🐧 bird 🐦 snake 🐍 turtle 🐢 whale 🐳 " +
        "octopus 🐙 bug 🐛 bee 🐝 honeybee 🐝 butterfly 🦋 snail 🐌 unicorn 🦄 crab 🦀 elephant 🐘 octocat 🐙 " +
        "+1 👍 thumbsup 👍 -1 👎 thumbsdown 👎 ok_hand 👌 punch 👊 fist ✊ v ✌️ wave 👋 raised_hand ✋ " +
        "open_hands 👐 point_up ☝️ point_down 👇 point_left 👈 point_right 👉 point_up_2 👆 raised_hands 🙌 pray 🙏 clap 👏 muscle 💪 " +
        "writing_hand ✍️ handshake 🤝 eyes 👀 speech_balloon 💬 thought_balloon 💭 zzz 💤 busts_in_silhouette 👥 bust_in_silhouette 👤 technologist 🧑‍💻 " +
        "heart ❤️ yellow_heart 💛 green_heart 💚 blue_heart 💙 purple_heart 💜 black_heart 🖤 orange_heart 🧡 broken_heart 💔 two_hearts 💕 sparkling_heart 💖 " +
        "sparkles ✨ star ⭐ star2 🌟 dizzy 💫 boom 💥 collision 💥 fire 🔥 zap ⚡ sunny ☀️ cloud ☁️ " +
        "snowflake ❄️ umbrella ☔ rainbow 🌈 ocean 🌊 earth_africa 🌍 earth_americas 🌎 earth_asia 🌏 globe_with_meridians 🌐 moon 🌔 seedling 🌱 " +
        "herb 🌿 four_leaf_clover 🍀 rose 🌹 cactus 🌵 christmas_tree 🎄 mushroom 🍄 " +
        "apple 🍎 banana 🍌 strawberry 🍓 lemon 🍋 pizza 🍕 hamburger 🍔 cookie 🍪 cake 🍰 birthday 🎂 coffee ☕ " +
        "tea 🍵 beer 🍺 beers 🍻 wine_glass 🍷 popcorn 🍿 " +
        "tada 🎉 confetti_ball 🎊 gift 🎁 balloon 🎈 trophy 🏆 medal_sports 🏅 1st_place_medal 🥇 crown 👑 gem 💎 soccer ⚽ " +
        "video_game 🎮 game_die 🎲 dart 🎯 art 🎨 musical_note 🎵 notes 🎶 headphones 🎧 movie_camera 🎥 camera 📷 tv 📺 " +
        "rocket 🚀 airplane ✈️ car 🚗 bike 🚲 ship 🚢 anchor ⚓ construction 🚧 rotating_light 🚨 traffic_light 🚥 house 🏠 " +
        "office 🏢 world_map 🗺️ " +
        "iphone 📱 computer 💻 desktop_computer 🖥️ keyboard ⌨️ floppy_disk 💾 cd 💿 bulb 💡 flashlight 🔦 battery 🔋 electric_plug 🔌 " +
        "wrench 🔧 hammer 🔨 hammer_and_wrench 🛠️ nut_and_bolt 🔩 gear ⚙️ toolbox 🧰 link 🔗 paperclip 📎 scissors ✂️ lock 🔒 " +
        "unlock 🔓 key 🔑 closed_lock_with_key 🔐 shield 🛡️ mag 🔍 mag_right 🔎 microscope 🔬 telescope 🔭 test_tube 🧪 alembic ⚗️ " +
        "package 📦 mailbox 📫 email ✉️ envelope ✉️ inbox_tray 📥 outbox_tray 📤 bell 🔔 no_bell 🔕 loudspeaker 📢 mega 📣 " +
        "satellite 📡 " +
        "memo 📝 pencil 📝 pencil2 ✏️ page_facing_up 📄 page_with_curl 📃 bookmark_tabs 📑 clipboard 📋 file_folder 📁 open_file_folder 📂 card_index_dividers 🗂️ " +
        "wastebasket 🗑️ calendar 📆 date 📅 chart_with_upwards_trend 📈 chart_with_downwards_trend 📉 bar_chart 📊 pushpin 📌 round_pushpin 📍 book 📖 books 📚 " +
        "notebook 📓 bookmark 🔖 label 🏷️ newspaper 📰 moneybag 💰 dollar 💵 credit_card 💳 watch ⌚ alarm_clock ⏰ stopwatch ⏱️ " +
        "hourglass ⌛ hourglass_flowing_sand ⏳ " +
        "white_check_mark ✅ heavy_check_mark ✔️ ballot_box_with_check ☑️ x ❌ negative_squared_cross_mark ❎ warning ⚠️ no_entry ⛔ no_entry_sign 🚫 question ❓ grey_question ❔ " +
        "exclamation ❗ heavy_exclamation_mark ❗ grey_exclamation ❕ bangbang ‼️ interrobang ⁉️ information_source ℹ️ recycle ♻️ heavy_plus_sign ➕ heavy_minus_sign ➖ heavy_multiplication_x ✖️ " +
        "100 💯 new 🆕 free 🆓 up 🆙 cool 🆒 ok 🆗 sos 🆘 copyright ©️ registered ®️ tm ™️ " +
        "arrow_up ⬆️ arrow_down ⬇️ arrow_left ⬅️ arrow_right ➡️ arrow_upper_right ↗️ arrow_lower_right ↘️ arrows_counterclockwise 🔄 arrow_forward ▶️ fast_forward ⏩ rewind ⏪ " +
        "back 🔙 soon 🔜 top 🔝 end 🔚 red_circle 🔴 orange_circle 🟠 yellow_circle 🟡 green_circle 🟢 large_blue_circle 🔵 purple_circle 🟣 " +
        "white_circle ⚪ black_circle ⚫ checkered_flag 🏁 triangular_flag_on_post 🚩 poland 🇵🇱"
}
