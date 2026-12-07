package com.hanul.autoclick

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView

/** 사용 방법. */
class HelpActivity : Activity() {

    private val topics = listOf(
        "처음 한 번: 접근성 서비스 켜기" to
            "설정 › 접근성 › 설치된 앱 › 자동클릭을 켜세요. 화면을 대신 누르는 데만 쓰고 화면 내용은 읽지 않아요.\n" +
            "Android 13 이상에서 켜지지 않으면 앱 정보 › 오른쪽 위 ⋮ › '제한된 설정 허용'을 누른 뒤 다시 켜세요.",
        "1개 포인트 모드" to
            "한 점을 정한 간격으로 계속 탭해요. 원 가운데 점이 누르는 자리예요. '+ 추가' › 1개 포인트를 고르고 간격을 정한 뒤 '화면에서 위치 정하기'를 누르세요.",
        "다중 포인트 모드" to
            "여러 위치를 순서대로 눌러요. 컨트롤러의 ⊕로 탭·길게 누르기·스와이프를 더하고, ⊖로 마지막 타깃을 빼요. " +
            "스와이프는 번호 원(시작)과 빈 원(끝) 두 개를 끌어서 정해요.",
        "컨트롤러" to
            "▶ 시작 / ■ 정지, 저장, 설정, ⌄ 접기, ✕ 닫기. 설정 버튼을 누르면 타깃 원·메뉴의 크기와 투명도, 메뉴 방향을 바로 바꿀 수 있고, 시나리오 편집도 열 수 있어요. 접으면 작은 원이 되고, 원을 누르면 다시 펼쳐져요. ▶로 시작하면 메뉴가 저절로 접혀요. 위치는 펼친 메뉴와 접은 원, 접은 화면과 펼친 화면마다 따로 기억해요. " +
            "펼쳤을 때나 접었을 때 아무 곳이나 길게 누르면(살짝 커짐) 끌어서 옮길 수 있어요. " +
            "실행 중에는 번호 원이 흐려져서 터치를 막지 않고, 접은 원에는 주황 테두리가 생겨요.",
        "첫 화면에서 바로 실행" to
            "가운데 큰 ▶를 누르면 컨트롤러가 뜨고 앱이 뒤로 가요. 누를 앱으로 가서 컨트롤러의 ▶를 누르세요. " +
                "아래 칩을 누르면 큰 ▶의 대상이 바뀌고, 고른 칩이나 위의 이름을 누르면 편집, 칩을 길게 누르면 메뉴가 열려요.",
        "글자 찾기" to
            "+ 추가 › '글자 찾기'로 만들어요. 금액(이상)·거리(이내)·포함할 글자·제외할 글자 조건에 맞는 목록 항목을 찾아 누르고, " +
                "'항목을 누른 뒤 누를 버튼'(예: 수락, 확인)을 나오는 순서대로 모두 누른 뒤 멈춰요. " +
                "조건에 맞는 팝업이 뜨면 그 팝업의 버튼을 바로 눌러요. 맞는 항목이 없으면 정한 간격마다 '새로고침' 같은 버튼을 눌러요. " +
                "앱 이용 약관에 따라 자동 조작이 금지될 수 있으니 주의하세요.",
        "화면 글자 보기" to
            "플로팅 메뉴의 화면 설정 › '화면 글자 보기'를 누르면 자동클릭이 지금 화면에서 읽은 글자 목록이 나와요. " +
                "여기에 나오는 글자는 글자 찾기에 쓸 수 있어요. 아무것도 안 나오면 그 앱은 글자를 그림으로 그리는 앱이에요.",
        "정지 조건" to
            "멈추지 않음, 횟수(바퀴 수), 시간 중에서 골라요. 언제든 ■나 빠른 설정 타일로 멈출 수 있어요.",
        "사람처럼 누르기" to
            "'탐지 방지'를 켜면 누를 때마다 간격이 기준값에서 ±0.2초 안에서 무작위로 바뀌어요. " +
            "위치 오차(± px)를 넣으면 누르는 자리도 조금씩 달라져요.",
        "시간 단위" to
            "시간 입력 칸 옆의 단위(ms·초·분)를 누르면 단위가 바뀌어요. 1.5초처럼 소수도 돼요.",
        "빠른 설정 타일" to
            "알림창 편집에서 '자동클릭' 타일을 추가하세요. 누를 때마다 띄우기 → 시작 → 정지 순으로 동작해요.",
        "폴드폰" to
            "접은 화면과 펼친 화면의 위치를 따로 저장해요. 처음 접으면 화면 비율에 맞춰 옮겨 놓으니, 거기서 원을 옮기면 접은 화면 위치로 저장돼요. 다시 펼치면 펼친 화면 위치로 돌아가요.",
        "백업" to
            "설정 › 백업에서 모든 시나리오를 파일로 내보내고, 다른 폰에서 가져올 수 있어요. 가져오면 기존 시나리오 뒤에 더해져요.",
        "잘 안 눌릴 때" to
            "누르는 시간을 조금 늘려 보세요 (탭 40ms → 80ms). 화면 크기가 바뀌면(폴드폰 접기·펼치기, 회전) 그 화면용 위치를 따로 기억해요.",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox()
        val content = vbox(12).apply { setPadding(dp(20), dp(8), dp(20), dp(32)) }
        root.addView(hbox(8).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addView(circleButton(R.drawable.ic_back, "뒤로", Palette.BG, Palette.TEXT) { finish() })
            addView(label("사용 방법", 17f, Palette.TEXT, HEAVY).apply { gravity = Gravity.CENTER }, lp(0, WRAP, 1f))
            addView(View(context), lp(dp(44), dp(44)))
        })
        root.addView(ScrollView(this).apply {
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }, lp(MATCH, 0, 1f))
        setContentView(root)
        applyInsets(root)
        topics.forEachIndexed { i, (title, body) ->
            content.addView(card().apply {
                addView(hbox(10).apply {
                    addView(label((i + 1).toString(), 13f, Palette.TEXT, HEAVY).apply {
                        gravity = Gravity.CENTER
                        background = oval(Palette.TINTS[i % Palette.TINTS.size])
                    }, lp(dp(28), dp(28)))
                    addView(label(title, 16f, Palette.TEXT, BOLD), lp(0, WRAP, 1f))
                })
                addView(label(body, 14f, Palette.TEXT2).apply {
                    setLineSpacing(0f, 1.35f)
                    setPadding(0, dp(10), 0, 0)
                })
            }, lp(MATCH, WRAP))
        }
    }
}
