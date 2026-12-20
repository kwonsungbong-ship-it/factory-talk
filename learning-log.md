# 학습 기록

매일 추가된 용어와 출처(영상·페이지)를 남깁니다.

## 2026-12-20 (첫 실행 · 안전·일상 업무 대화 + 신발 자재)
방식: 유튜브 링크를 Gemini(gemini-3.8-flash)가 GitHub Actions에서 직접 분석 → 후보 72개 → 기존 사전과 중복 제거·검토 후 22개 추가.

출처
- 150 câu giao tiếp thông dụng trong công ty – công xưởng, Tập 1 — https://www.youtube.com/watch?v=bzkq9sGi_JY (후보 32개 → 19개 채택)
- Từ vựng tiếng Trung công ty giày da — https://www.youtube.com/watch?v=7_JLfsXmImI (후보 40개 → 3개 채택)
- 재시도 성공: Korean Expressions for Factory Workers and Production Floor — https://www.youtube.com/watch?v=OW2oK-5xseQ (후보 40개 → 11개 채택)
- 재시도 성공: Từ vựng máy móc công cụ tiếng Hàn qua tranh ảnh — https://www.youtube.com/watch?v=YWa_clb4XPY (후보 23개 → 4개 채택; gemini-flash-latest)
- 합계 37개 추가 (첫 실행이라 평소 10~15개보다 많음)

제외한 후보
- 갑피·설포·아일렛·라스트·안감·인솔 등: 기존 사전에 있음
- 하이힐·슬리퍼·남성화·여성화·나파·에코 가죽: 스포츠화 공장과 거리가 멂
- "발가락 토 박스 = Mõm giày = 鞋口": 鞋口는 발목(칼라)이라 영상 내용과 불일치
- "부츠 = Ủng": ủng은 장화에 가까워 부정확
- 기계·먼지·가위·스위치·망치·자·전선 등: 너무 일반적인 단어
- 포장·라벨·수량·검사·불량·합격·작업지시·잔업·드라이버·스패너: 이미 있음
- 장화=ủng: 신발 공장 맥락에서 혼동 우려(신발 품목 '부츠'와 섞임)
- 재단기 중국어: 영상의 裁剪机(의류용) 대신 신발 공장 표준 裁断机, 베트남어 máy chặt 병기
- 라인 정지 중국어: 영상의 停产线 대신 현장 표현 停线

## 2026-12-21 (신발 부위·구조)
방식: 유튜브 링크 3개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-20_2130.json) → 후보 104개 → 기존 사전과 중복 제거·검토 후 15개 추가.

출처
- Anatomy of a Running Shoe: Upper, Midsole, Outsole and More! — https://www.youtube.com/watch?v=XDZ0a0sX0UU (후보 24개 → 4개 채택; gemini-3.8-flash)
- Footwear Construction 101 - Parts of a sneaker and shoe assembly — https://www.youtube.com/watch?v=uuDvrVuLNco (후보 40개 → 6개 채택; gemini-3.8-flash)
- Tiếng Trung giao tiếp chủ đề xí nghiệp giày dép - Phần 2: Sản xuất giày dép — https://www.youtube.com/watch?v=LR1rkEj4CiQ (503 4회 후 gemini-flash-latest로 성공; 후보 40개 → 5개 채택)
- 실패 영상 없음

수정해서 넣은 것
- 오버레이 중국어: 补强片/面层贴片 → 贴片 (补强片은 보강재와 혼동)
- 땀뜀 중국어: 掉针 → 跳针 (현장 표준)
- 컵솔 중국어: 盒式鞋底 → 杯底, 베트남어 đế cup
- 파팅 라인 중국어: 合模分型线 → 分模线
- 전족부 베트남어: phần mũi bàn chân → phần trước bàn chân
- 풀탭 베트남어(que cài), 러그·플렉스 홈 중국어(底纹凸耳, 易折弯槽): 근거 부족해 비움

제외한 후보와 이유
- 갑피·중창·겉창·안창·설포·신발끈·힐카운터·토박스·뱀프·탑라인·사이드월·라스트·바인딩·가류·보드 라스팅·처리제·핫멜트 등: 기존 사전에 있음
- 토 스프링·스로트·내측/외측: 기존 항목(토 스프링 높이, U-스로트 폭, 안쪽/바깥쪽)과 겹침
- 쿼터 패널(鞋帮侧片): 중국어 后帮이 기존 '뒷골(힐 라스팅)'과 겹쳐 혼동 우려, 베트남어 불확실
- 거싯(lưỡi gà liền / 鞋舌翼), 머드가드, 언더레이, 내측 지지대, 로커솔, 솔 플레어, 힐 베벨, 중족부: 베트남어·중국어 현장 용어 확신 부족 또는 러닝화 마케팅 용어
- 컬러 브레이크, 채널 스티치, 아웃솔 웹, 컬러 댐, 산 에칭, 동 몰드: 주제 밖이거나 표기 불확실
- 각종 라스팅기·버핑기·스키빙기·냉각기·가류 가마 등 설비: 금요일(설비) 주제로 보류
- 되박음(도메), 원자재 불출증, 스택 하이트, 라스트 대차: 하루 15개 상한으로 보류
- 벨크로·미드솔·제조 지시서·위치 어긋남·수선: 기존 사전에 있음
