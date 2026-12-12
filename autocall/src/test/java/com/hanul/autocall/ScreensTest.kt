package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 사용자가 보낸 콜 화면 캡처의 글자·위치로 만든 검사.
 * 화면 읽기(CallReader)와 판정(Judge)이 기본 규칙에서 기대대로 나오는지 본다.
 * 위치는 캡처에서 눈으로 잰 값이라 대략적이다.
 */
class ScreensTest {

    private val pkg = "kakao.driver"

    private fun t(text: String, l: Int, top: Int, r: Int, b: Int, clickable: Boolean = false) =
        Node(pkg, null, text, text, Box(l, top, r, b), clickable)

    /** 누를 수 있는 줄(목록의 콜 한 줄). all은 안에 든 글자 전부. */
    private fun row(l: Int, top: Int, r: Int, b: Int, vararg inside: Node): List<Node> =
        listOf(Node(pkg, null, "", inside.joinToString(" ") { it.text }, Box(l, top, r, b), true)) + inside

    private fun snap(nodes: List<Node>) = Snapshot(nodes, setOf(pkg))

    private val cfg = Config.defaults()
    private val korea = Korea.build(java.io.File("src/main/assets/korea.tsv").readLines())

    private fun judge(c: Call, final: Boolean) = Judge.judge(null, c, cfg, final).verdict

    // region 화면

    /** 펼친 화면 목록 (5.2km 경유콜, 12.0km 내수읍 콜). */
    private val listUnfolded = listOf(
        t("콜 대기", 120, 130, 270, 185, true),
        t("내위치 : 충북 청주시 흥덕구 가경동 931 수풀림아트", 475, 415, 1325, 460),
        t("출발지", 20, 635, 130, 680), t("도착지", 450, 635, 560, 680), t("실제수익", 1350, 635, 1500, 680),
    ) + row(
        0, 710, 1802, 885,
        t("5.2km", 20, 750, 170, 795), t("봉명2.송정동", 20, 805, 240, 850),
        t("청주시서원구 산남동 주소확인필요", 465, 750, 1040, 795), t("경유 | 제휴 | 50분", 465, 805, 760, 850),
        t("24,000", 1355, 750, 1485, 795), t("현금 | 확정", 1355, 805, 1535, 850),
    ) + row(
        0, 890, 1802, 1065,
        t("12.0km", 20, 930, 160, 975), t("율량.사천동", 20, 985, 215, 1030),
        t("청주시청원구 내수읍내수리 삼일아파트", 465, 930, 1110, 975), t("추천가 | 제휴 | 15분", 465, 985, 795, 1030),
        t("24,000", 1355, 930, 1485, 975), t("현금 | 확정", 1355, 985, 1535, 1030),
    ) + listOf(
        t("정렬옵션", 400, 1800, 545, 1850, true),
        t("새로고침", 1300, 1800, 1450, 1850, true),
    )

    /** 접은 화면 목록 (1.9km, 도착지가 '…'로 잘림). */
    private val listFolded = row(
        0, 705, 857, 880,
        t("1.9km", 20, 745, 135, 790), t("강서제1동", 20, 798, 190, 842),
        t("청주시흥덕구 가경동 주…", 230, 745, 645, 790), t("추천가 | 제휴 | 7분", 230, 798, 535, 842),
        t("16,000", 650, 745, 775, 790), t("현금 | 확정", 650, 798, 822, 842),
    ) + listOf(t("새로고침", 595, 1800, 740, 1850, true))

    /** '화면 글자' 패널에 나온 목록 한 줄 (2.5km 복대1동 → 신성동). */
    private val listPanel = row(
        0, 930, 1100, 1070,
        t("2.5km", 40, 945, 160, 985), t("복대1동", 40, 1013, 180, 1053),
        t("청주시흥덕구 신성동 신성교회", 330, 945, 775, 985), t("추천가 | 제휴 | 16분", 330, 1017, 660, 1057),
        t("20,000", 830, 945, 960, 985), t("현금 | 확정", 830, 1013, 1025, 1053),
    )

    /** 상세 화면 (출발 율량동 → 도착 내수읍내수리). 뒤에 목록 글자가 깔려 있다고 가정. */
    private fun detail(walk: String = "도보 12.0km(약240분 )", info: String = "제휴 | 약 15분 운행") = listUnfolded + listOf(
        t("도착", 778, 565, 885, 648), t("약 15분 운행", 905, 580, 1075, 630),
        t("출발", 635, 820, 742, 900), t(walk, 760, 840, 1085, 885),
        t("증평군", 1075, 385, 1155, 420), t("청주", 800, 1005, 855, 1040),
        t("출발", 80, 1320, 150, 1370), t("청주시청원구 율량동 삼창수산 청주율량점", 170, 1320, 860, 1370),
        t("도착", 80, 1400, 150, 1450), t("청주시청원구 내수읍내수리 삼일아파트", 225, 1400, 870, 1450),
        t(info, 170, 1460, 490, 1505),
        t("실제", 80, 1535, 150, 1575), t("현금 | 확정 | 24,000", 170, 1535, 545, 1580),
        t("수익", 80, 1595, 150, 1635), t("추천가", 180, 1595, 300, 1645),
        t("닫기", 38, 1688, 555, 1845, true), t("수락", 556, 1688, 1763, 1845, true),
    )

    /** 접은 화면 팝업 (넘기기 / 확인). 위쪽에 목록이 깔려 있다고 가정. 출발 주소 두 줄은 가정한 글자. */
    private val popup = listFolded + listOf(
        t("도보 1.1km / 약 18분", 60, 900, 600, 950),
        t("충북 청주 흥덕구 복대동", 60, 970, 600, 1010), t("지웰시티 2차", 60, 1015, 400, 1055),
        t("충북 청주 청원구 내덕동", 60, 1100, 600, 1140), t("우성아파트", 60, 1145, 300, 1185),
        t("약 24분 운행", 60, 1220, 350, 1260),
        t("카드 | 확정", 60, 1290, 300, 1330), t("17,600", 500, 1290, 700, 1330),
        t("넘기기", 40, 1400, 420, 1500, true), t("확인", 440, 1400, 820, 1500, true),
    )

    // endregion

    @Test fun listUnfolded_readsBothRows() {
        val calls = CallReader.list(snap(listUnfolded), listOf("새로고침"))
        assertEquals(2, calls.size)
        val a = calls[0]
        assertEquals(5.2, a.startKm!!, 0.001)
        assertEquals("봉명2.송정동", a.start)
        assertEquals("청주시서원구 산남동 주소확인필요", a.dest)
        assertEquals(50, a.minutes)
        assertEquals(24000, a.price)
        val b = calls[1]
        assertEquals(12.0, b.startKm!!, 0.001)
        assertEquals("청주시청원구 내수읍내수리 삼일아파트", b.dest)
        assertEquals(15, b.minutes)
        // 둘 다 출발지 3km 초과
        assertEquals(Verdict.SKIP, judge(a, false))
        assertEquals(Verdict.SKIP, judge(b, false))
    }

    @Test fun listFolded_truncatedDest_opens() {
        val c = CallReader.list(snap(listFolded), listOf("새로고침")).single()
        assertEquals(1.9, c.startKm!!, 0.001)
        assertEquals("강서제1동", c.start)
        assertEquals(7, c.minutes)
        assertEquals(16000, c.price)
        // 제휴도 일반 콜과 같게: 운행 7분 12,800 ≤ 16,000. 도착지가 잘려 열어서 본다.
        assertEquals(Verdict.MAYBE, judge(c, false))
        // 금액이 모자라면 잘려도 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { basePrice = 16_000; stepDownOn = false }, false).verdict)
    }

    @Test fun listPanel_noGo() {
        Korea.use(korea)
        val c = CallReader.list(snap(listPanel), listOf("새로고침")).single()
        assertEquals("청주시흥덕구 신성동 신성교회", c.dest)
        assertEquals(20000, c.price)
        assertEquals(16, c.minutes)
        // 운행 16분 → 18,400 ≤ 20,000 → 잡음
        assertEquals(Verdict.GRAB, judge(c, false))
        // 흥덕구를 운행하지 않는 지역으로 → 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도 청주시 흥덕구" }, false).verdict)
        // 충청북도 전체를 빼도 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도" }, false).verdict)
        // 다른 구는 상관없음
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도 청주시 상당구" }, false).verdict)
    }

    /** 프로 단독배정 상세 (세로 1080x2520, 아래쪽 창, 버튼 '단독배정 수락') — 선우 12-12 18:41 기록 그대로. */
    @Test fun proSoloDetail_acceptButtonRecognized() {
        val sheet = listOf(
            t("프로 단독배정", 364, 1428, 716, 1515),
            t("출발", 96, 1599, 188, 1671), t("가경동 효자집생고기", 212, 1599, 639, 1671),
            t("도착", 96, 1695, 188, 1767), t("충북 청주 흥덕구 복대동 핑크프로이드", 212, 1695, 984, 1839),
            t("약 10분 운행", 212, 1839, 482, 1911),
            t("실제 수익", 96, 1935, 188, 2079), t("카드 | 확정 | 12,800", 212, 1935, 690, 2007),
            Node(pkg, null, "", "닫기", Box(48, 2127, 343, 2328), true), t("닫기", 140, 2184, 252, 2271),
            Node(pkg, null, "", "단독배정 수락", Box(343, 2127, 1032, 2328), true), t("단독배정 수락", 512, 2184, 864, 2271),
        )
        val s = snap(sheet)
        assertEquals("단독배정 수락", CallReader.acceptButton(s)?.all)
        // 이름이 바뀌어도 '수락'으로 끝나는 버튼 하나면 수락 버튼 (선우 12-12)
        val renamed = sheet.map { if (it.all == "단독배정 수락") Node(pkg, null, it.text.replace("단독배정 수락", "바로 수락"), it.all.replace("단독배정 수락", "바로 수락"), it.bounds, it.clickable) else it }
        assertEquals("바로 수락", CallReader.acceptButton(snap(renamed))?.all)
        // 목록 줄마다 '콜수락'이 있으면(여럿) 수락 버튼 아님
        val rows = listOf(t("콜수락", 800, 500, 1000, 560, true), t("콜수락", 800, 700, 1000, 760, true))
        assertEquals(null, CallReader.acceptButton(snap(rows)))
        // 카카오 단독배정 상세와 티맵 '콜수락' 하나가 같이 보여도 카카오 버튼
        assertEquals("단독배정 수락", CallReader.acceptButton(snap(sheet + rows.take(1)))?.all)
        val c = CallReader.detail(s)
        assertEquals(10, c.minutes)
        assertEquals(12800, c.price)
        assertEquals("충북 청주 흥덕구 복대동 핑크프로이드", c.dest)
    }

    @Test fun detail_readsInfoSection_notBackgroundList() {
        val s = snap(detail())
        val c = CallReader.detail(s)
        assertEquals(12.0, c.startKm!!, 0.001)
        assertEquals(15, c.minutes)
        assertEquals(24000, c.price)
        assertEquals("청주시청원구 율량동 삼창수산 청주율량점", c.start)
        assertEquals("청주시청원구 내수읍내수리 삼일아파트", c.dest)
        assertEquals(Verdict.SKIP, judge(c, true))
    }

    @Test fun detail_near_naesuri_affiliate() {
        Korea.use(korea)
        val c = CallReader.detail(snap(detail(walk = "도보 2.0km(약40분 )")))
        assertEquals(2.0, c.startKm!!, 0.001)
        // 운행 15분 → 16,000 ≤ 24,000 → 잡음 (제휴도 일반 콜과 같게)
        assertEquals(Verdict.GRAB, judge(c, true))
        // 내수읍을 운행하지 않는 지역으로 → 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도 청주시 청원구 내수읍" }, true).verdict)
        // 비선호지역 설정 금액 25,000 > 24,000 (계산 16,000은 넘음) → 수락 안 하고 열어 둠, 24,000이면 잡음, 10,000이면 최소 수락 요금(16,000)으로
        fun dis(p: Int) = Config.defaults().apply { dislikes += FixedArea(name = "내수", places = "충청북도 청주시 청원구", price = p) }
        assertEquals(Verdict.OPEN, Judge.judge(null, c, dis(25000), true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, c, dis(24000), true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, c, dis(10000), true).verdict)
    }

    @Test fun detail_noAffiliate_grabs_evenIfBackgroundHasAffiliate() {
        val c = CallReader.detail(snap(detail(walk = "도보 2.0km(약40분 )", info = "약 15분 운행")))
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults(), true).verdict)
    }

    @Test fun popup_readsPopupOnly_andConfirms() {
        val s = snap(popup)
        val c = CallReader.popup(s)
        assertEquals(1.1, c.startKm!!, 0.001)
        assertEquals(24, c.minutes)
        assertEquals(17600, c.price)
        assertEquals("충북 청주 흥덕구 복대동", c.start)
        assertEquals("충북 청주 청원구 내덕동 우성아파트", c.dest)
        // 운행 24분 → 20,000원 필요 → 안 잡음
        assertEquals(Verdict.SKIP, judge(c, false))
    }

    @Test fun popup_neverWord_ignoresListBehind() {
        // 뒤에 깔린 목록에 '예약콜 리스트' 제목과 '탁송' 줄이 있어도 팝업은 넘기지 않는다 (상세에서 판정).
        val behind = listOf(t("예약콜 리스트", 0, 600, 400, 650), t("탁송 | 5분", 230, 660, 535, 700))
        val c = CallReader.popup(snap(behind + popup))
        assertEquals(null, CallReader.popupNever(c, cfg))
        // 팝업 안에 '탁송'이 있으면 넘긴다.
        val own = popup.map { if (it.text == "카드 | 확정") t("탁송 | 카드 | 확정", 60, 1290, 300, 1330) else it }
        assertEquals("탁송", CallReader.popupNever(CallReader.popup(snap(own)), cfg))
    }

    // region 판정만

    private fun call(dest: String, km: Double? = 2.0, min: Int? = 20, price: Int? = 20000, extra: String = "") =
        Call(km, min, price, "복대1동", dest, "$dest $extra")

    @Test fun shortTrip_grab() {
        assertEquals(Verdict.GRAB, judge(call("청주시흥덕구 복대동", 1.2, 4, 12100), true))
        // 기본요금(12,000원) 이하는 조건이 맞아도 열어 두고 수락은 직접 (선우)
        assertEquals(Verdict.OPEN, judge(call("청주시흥덕구 복대동", 1.2, 4, 12000), true))
    }

    @Test fun shortTrip_tooLong_skip() {
        // 운행 6분 계산 12,800원: 800원 할인하면 12,000원이지만 기본요금 이하라 열어 두기만
        assertEquals(Verdict.OPEN, judge(call("청주시흥덕구 복대동", 1.2, 6, 12000), true))
        assertEquals(Verdict.SKIP, Judge.judge(null, call("청주시흥덕구 복대동", 1.2, 6, 12000), Config.defaults().apply { stepDownOn = false }, true).verdict)
        assertEquals(Verdict.SKIP, judge(call("청주시흥덕구 복대동", 1.2, 8, 12000), true))
    }

    @Test fun cheongju_under16000_skip() = assertEquals(Verdict.SKIP, judge(call("청주시흥덕구 복대동", price = 15000), true))

    @Test fun ladder_bokdae8min_12800skip_13600grab() {
        // 운행 8분 13,600원: 구간 할인(12,800원), 그보다 낮으면 안 잡음
        assertEquals(Verdict.GRAB, judge(call("청주시흥덕구 가경동", min = 8, price = 12800), true))
        assertEquals(Verdict.SKIP, judge(call("청주시흥덕구 가경동", min = 8, price = 12700), true))
        assertEquals(Verdict.SKIP, Judge.judge(null, call("청주시흥덕구 가경동", min = 8, price = 12800), Config.defaults().apply { stepDownOn = false }, true).verdict)
        assertEquals(Verdict.GRAB, judge(call("청주시흥덕구 가경동", min = 6, price = 12800), true))
        assertEquals(Verdict.GRAB, judge(call("청주시흥덕구 가경동", min = 8, price = 13600), true))
    }

    @Test fun ladder_notCityDong_noCap() =
        assertEquals(Verdict.SKIP, judge(call("충북 음성군 맹동면 두성리", min = 40, price = 18400), true))

    @Test fun minutesUnknown_open() = assertEquals(Verdict.OPEN, judge(call("청주시흥덕구 가경동", min = null, price = 14000), true))

    @Test fun startOver3km_skip() = assertEquals(Verdict.SKIP, judge(call("청주시흥덕구 복대동", km = 3.1, price = 50000), true))

    @Test fun innovationCity_jincheon() {
        Korea.use(korea)
        assertEquals(Verdict.GRAB, judge(call("충북 진천군 덕산읍 혁신도시아파트", price = 20000), true))
        val c = Config.defaults().apply { noGo += "충청북도 진천군 덕산읍" }
        assertEquals(Verdict.SKIP, Judge.judge(null, call("충북 진천군 덕산읍 혁신도시아파트", price = 20000), c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call("충북 진천군 진천읍 읍내리", price = 20000), c, true).verdict)
    }

    @Test fun jincheon_duchonri_grab() =
        assertEquals(Verdict.GRAB, judge(call("충북 진천군 덕산읍 두촌리", price = 20000), true))

    @Test fun innovationCity_eumseong_grab() =
        assertEquals(Verdict.GRAB, judge(call("충북 음성군 맹동면 두성리", price = 20000), true))

    /** 같은 이름 지역(봉명동: 청주 흥덕구·천안 동남구·대전 유성구)은 시·군·구로 가린다. */
    @Test fun sameName_bongmyeong() {
        Korea.use(korea)
        Regions.use(Regions.build(java.io.File("src/main/assets/regions.tsv").readLines()))
        val c = Config.defaults().apply { noGo += "충청북도 청주시 흥덕구" }
        fun v(dest: String) = Judge.judge(null, call(dest, price = 40000), c, true).verdict
        assertEquals(Verdict.GRAB, v("대전시 유성구 봉명동"))
        assertEquals(Verdict.GRAB, v("천안시동남구 봉명동"))
        assertEquals(Verdict.SKIP, v("청주시흥덕구 봉명동"))
        assertEquals(Verdict.SKIP, v("청주 봉명동"))
        // 시·군·구 없이 동만 있으면 가까운(청주) 것으로 본다
        assertEquals(Verdict.SKIP, v("봉명동 123"))
        // 대전을 빼면 대전 봉명동만 빠진다
        val d = Config.defaults().apply { noGo += "대전광역시" }
        assertEquals(Verdict.SKIP, Judge.judge(null, call("대전시 유성구 봉명동", price = 40000), d, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call("청주시흥덕구 봉명동", price = 40000), d, true).verdict)
    }

    @Test fun myeon_and_eup_noGo() {
        Korea.use(korea)
        val c = Config.defaults().apply { noGo += "충청북도 청주시 상당구"; noGo += "충청북도 청주시 청원구 오창읍" }
        fun v(dest: String) = Judge.judge(null, call(dest, price = 40000), c, true).verdict
        assertEquals(Verdict.SKIP, v("청주시상당구 미원면 미원리"))
        assertEquals(Verdict.SKIP, v("청주시청원구 오창읍여천리"))
        assertEquals(Verdict.GRAB, v("청주시청원구 율량동"))
        assertEquals(Verdict.GRAB, v("청주시흥덕구 복대동"))
    }

    @Test fun roadOnly_timeFare() {
        assertEquals(Verdict.GRAB, judge(call("청주시흥덕구 2순환로 1234"), true))
        assertEquals(Verdict.GRAB, judge(call("청주시흥덕구 2순환로 1234"), false))
    }

    @Test fun addressCheckNeeded_grab() =
        assertEquals(Verdict.GRAB, judge(call("청주시서원구 산남동 주소확인필요", price = 24000), true))

    @Test fun waypoint_timeFare() {
        // 경유: 운행 시간별 금액. 20분 → 20,000원 이상이면 잡음, 50분 → 36,000원 필요.
        assertEquals(Verdict.GRAB, judge(call("청주시서원구 산남동", price = 24000, extra = "경유"), true))
        assertEquals(Verdict.SKIP, judge(call("청주시서원구 산남동", min = 50, price = 24000, extra = "경유 | 50분"), true))
        // 제휴+경유: 운행 20분 금액 이상이면 열기만, 못 미치면 제외.
        assertEquals(Verdict.OPEN, judge(call("청주시서원구 산남동", price = 30000, extra = "경유 | 제휴"), true))
        assertEquals(Verdict.SKIP, judge(call("청주시서원구 산남동", min = 50, price = 24000, extra = "경유 | 제휴 | 50분"), true))
    }

    @Test fun neverWord_skip() {
        val custom = Config.defaults().apply { never = "예약" }
        assertEquals(Verdict.SKIP, Judge.judge(null, call("청주시흥덕구 복대동", extra = "예약"), custom, true).verdict)
    }

    @Test fun norm_keepsInnovationCity() {
        assertEquals("진천덕산읍혁신도시아파트", Text.norm("충북 진천군 덕산읍 혁신도시아파트"))
        assertEquals("청주흥덕구복대동", Text.norm("청주시흥덕구 복대동"))
        assertEquals("청주흥덕구복대동", Text.norm("충북 청주 흥덕구 복대동"))
    }

    @Test fun noGo_province_and_otherCity() {
        Korea.use(korea)
        val c = Config.defaults().apply { noGo += "전라남도"; noGo += "대전광역시" }
        fun v(dest: String, min: Int = 60) = Judge.judge(null, call(dest, min = min, price = 60000), c, true).verdict
        assertEquals(Verdict.SKIP, v("전남 목포시 용해동"))
        assertEquals(Verdict.SKIP, v("목포시 상동"))
        assertEquals(Verdict.SKIP, v("대전시 유성구 대학로 99"))
        // 운행하지 않는 지역이 아니면 운행 시간으로 판단 (60분 → 41,600원)
        assertEquals(Verdict.GRAB, v("충북 진천군 문백면 구곡리"))
        assertEquals(Verdict.GRAB, v("전북 전주시 완산구 효자동"))
    }

    // endregion

    @Test fun assignedAndListScreen() {
        val assigned = snap(listOf(t("배정 완료", 0, 0, 300, 80), t("밀어서 고객에게 도착알림", 0, 1600, 800, 1700)))
        assertEquals(true, Engine.assigned(assigned))
        assertEquals(false, Engine.listScreen(assigned, listOf("새로고침")))
        val list = snap(listOf(t("새로고침", 0, 1700, 400, 1800, clickable = true)))
        assertEquals(false, Engine.assigned(list))
        assertEquals(true, Engine.listScreen(list, listOf("새로고침")))
        assertEquals(false, Engine.waitScreen(list))
        assertEquals(false, Engine.waitScreen(assigned))
        // 콜 대기 첫 화면 (콜 리스트 버튼, N 표시 따로)
        val wait = snap(listOf(t("콜 찾기 종료", 0, 100, 300, 160), t("콜 리스트", 300, 1780, 600, 1840, clickable = true), t("N", 620, 1760, 660, 1800)))
        assertEquals(true, Engine.waitScreen(wait))
    }

    @Test fun noGoWithBuildingGlued() {
        val c = Call(1.0, 30, 50_000, "가경동", "오송읍오송역서한이다음노블리스아파트", "가경동 오송읍오송역서한이다음노블리스아파트 50,000원")
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도 청주시 흥덕구 오송읍" }, false).verdict)
    }

    /** 상세에서 도착 주소가 '읍까지'와 '아파트 이름' 두 칸으로 나뉜 콜: 둘을 이어 읽어 오송읍으로 판단. */
    @Test fun detail_destSplitIntoAddressAndApartment() {
        val s = snap(listOf(
            t("출발", 20, 300, 100, 340), t("청주시 흥덕구 가경동", 120, 300, 600, 340),
            t("도착", 20, 400, 100, 440), t("충북 청주시 흥덕구 오송읍", 120, 395, 600, 425),
            t("오송역서한이다음노블리스아파트", 120, 428, 640, 458),
            t("1.0km", 20, 500, 200, 540), t("약 30분 운행", 220, 500, 400, 540), t("50,000원", 420, 500, 600, 540),
            t("닫기", 20, 900, 300, 1000, true), t("수락", 320, 900, 700, 1000, true),
        ))
        val c = CallReader.detail(s)
        assertEquals("충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트", c.dest)
        assertEquals("청주시 흥덕구 가경동", c.start)
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults(), true).verdict)
        val no = Config.defaults().apply { noGo += "충청북도 청주시 흥덕구 오송읍" }
        assertEquals(Verdict.SKIP, Judge.judge(null, c, no, true).verdict)
    }

    /** 사진(12/9 21:24) 콜 그대로: 도착지에 동 없이 도로명만. 예전엔 '콜 선택 지역 밖'으로 안 잡음 → 이제 잡음. */
    @Test fun photo_roadOnlyDest_grabs() {
        val d = "충북 청주시 흥덕구 덕암로103번길 28"
        val c = Call(0.3, 4, 12_800, "", d, "0.3km $d 4분 12,800원")
        val j = Judge.judge(null, c, Config.defaults(), true)
        assertEquals(j.reason, Verdict.GRAB, j.verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도 청주시 흥덕구" }, true).verdict)
    }

    /** 읍 뒤에 상세주소 대신 아파트 이름만 있는 도착지. */
    @Test fun eupThenApartment_grabs() {
        val d = "충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트"
        val c = Call(0.3, 20, 30_000, "", d, "0.3km $d 20분 30,000원")
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults(), true).verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { noGo += "충청북도 청주시 흥덕구 오송읍" }, true).verdict)
    }

    /** 고정 금액 지역 '흥덕구 봉명동': 도착지에서 구와 동 사이에 도로명이 끼어 있어도 맞음. */
    @Test fun fixedArea_roadBetweenGuAndDong() {
        val cfg = Config.defaults().apply { fixedAreas += FixedArea(name = "봉명", places = "흥덕구 봉명동", price = 10_000) }
        val c = Call(0.3, 4, 12_800, "", "충북 청주시 흥덕구 덕암로103번길 28 봉명동", "")
        assertEquals(Verdict.GRAB, Judge.judge(null, c, cfg, true).verdict)
        assertEquals("흥덕구 봉명동", Judge.place(c.dest, listOf("흥덕구 봉명동")))
        // 다른 구의 봉명동은 아님
        assertEquals(null, Judge.place("충남 천안시 동남구 봉명동", listOf("흥덕구 봉명동")))
    }

    /** 도로명이 어디에 있든 지역(시·구·읍)은 같게 읽음. */
    @Test fun roadAnywhere_sameArea() {
        val no = Config.defaults().apply { noGo += "충청북도 청주시 흥덕구 오송읍" }
        for (d in listOf(
            "충북 청주시 흥덕구 오송읍 오송생명14로 217",
            "충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트",
            "충북 청주시 흥덕구 오송생명14로 217 오송읍",
            "청주시흥덕구 오송읍",
        )) {
            val c = Call(0.3, 20, 30_000, "", d, "")
            assertEquals(d, Verdict.SKIP, Judge.judge(null, c, no, true).verdict)
        }
        val c = Call(0.3, 20, 30_000, "", "충북 청주시 흥덕구 덕암로103번길 28", "")
        assertEquals(Verdict.GRAB, Judge.judge(null, c, no, true).verdict)
    }
}
