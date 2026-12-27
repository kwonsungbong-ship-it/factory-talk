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

## 2026-12-22 (자재)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-21_2129.json) → 3개 성공, 후보 61개 → 기존 사전과 중복 제거·검토 후 14개 추가.

출처
- Synthetic Leather Manufacturing Industrial Process Overview — https://www.youtube.com/watch?v=hOZueotFzfc (후보 26개 → 7개 채택; gemini-3.8-flash)
- Tennis Shoe Upper Materials Explained — https://www.youtube.com/watch?v=iUE4ZxsyT8k (후보 13개 → 0개 채택, 통기성은 위 영상과 중복; gemini-3.8-flash)
- 革靴の基礎知識―革素材編― — https://www.youtube.com/watch?v=K7mY4APdxtI (후보 22개 → 7개 채택; gemini-3.8-flash)

실패 영상
- Từ vựng tiếng Trung về IQC - Nguyên vật liệu đầu vào — https://www.youtube.com/watch?v=n9rHJxsO6lg (gemini-3.8-flash·gemini-flash-latest 모두 503 과부하, 다른 영상이 성공해 재시도 안 함 → 다음에 다시 시도 가능)

수정해서 넣은 것
- 기포(원단) → "베이스 원단(기포)" + 혼동 표시: 기존 '기포 = 공기방울(气泡)'과 음성인식 혼동 우려. 중국어 底布 → 合成革 업계 표준 基布
- PVC 가죽 중국어: PVC皮革 → PVC革
- 광택/무광 마감 두 항목 → "유광 / 무광" 한 줄로, 중국어 光亮处理/哑光处理 → 亮面/哑光
- 무늬(가죽결) 중국어: 纹理 → 皮纹
- 탄닌 무두질 → 식물성 무두질(베지터블), 베트남어 thuộc da thảo mộc → thuộc da thực vật
- 은면·육면 두 후보를 한 줄로 합침
- 돼지가죽 베트남어에 da lợn 병기

제외한 후보와 이유
- 합성피혁·인조가죽·스웨이드·갑피·메쉬·니트 갑피·TPU·엠보싱·버핑·재단·라스팅·아웃솔·중창: 기존 사전에 있음
- 안료(色浆은 안료 페이스트), 코팅·나이프/롤러 코팅·건조 및 큐어링·롤 권취: 합성피혁 원단 공장 공정이라 신발 공장에선 쓰임 적음, 베트남어 번역 불확실
- 코렉티드 그레인(da phủ bóng), 스플릿(lạng/xẻ da): 베트남어 현장 용어 확신 부족
- 코도반·악어가죽·가죽구두·바이오 기반 가죽·케블라: 스포츠화 공장과 거리가 멂
- 내스크래치성·유연성·방수성·내구성·쿠셔닝·품질 검사·합성 소재·직조·내측·전족부: 너무 일반적이거나 기존 항목과 겹침

## 2026-12-23 (공정)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-22_2133.json) → 4개 모두 성공(일부 503 재시도 후), 후보 99개 → 기존 사전과 중복 제거·검토 후 10개 추가.

출처
- Từ vựng tiếng Trung công việc sản xuất đế giày (tiếp) — https://www.youtube.com/watch?v=IUk3NZKlljc (후보 40개 → 8개 채택; 503 3회 후 gemini-flash-latest)
- From Sketch to Sole: A Shoe's Journey — https://www.youtube.com/watch?v=1F89iwNqc44 (후보 18개 → 1개 채택; gemini-3.8-flash)
- 靴工場の仕事（就労支援者向け動画） — https://www.youtube.com/watch?v=8xajGAOkJJA (후보 19개 → 0개 단독 채택, 혼련(練り機) 근거로 사용; gemini-3.8-flash)
- Quy trình dập cắt vật tư giày dép trẻ em tại xưởng Khải Kento — https://www.youtube.com/watch?v=rUXFgsiWxus (후보 22개 → 1개 채택; gemini-3.8-flash)
- 실패 영상 없음

수정해서 넣은 것
- 원료 배합(配料) → 혼련(炼胶)으로 대체: '배합'은 기존 '컴파운드(배합)'와 겹침. 일본 영상 練り機와 베트남 영상 开炼机 근거
- 오픈 롤 베트남어: 영상의 máy cán ra liệu → máy cán
- 수세 → "아웃솔 수세(물 세척)", 중국어 大底水洗, 베트남어 rửa đế (영상: máy sấy khô đế sau rửa)
- 테스트 프레스: 试压料 → 试压, 한국어 "시험 프레스(시압)"
- 조색 베트남어: 영상 자막 sửa màu → 현장 표준 pha màu
- 성형 자재 배출(成型发料) → 자재 불출(발료) = phát liệu = 发料 (지난 12-21 보류분 '원자재 불출'과 같은 뜻)
- 깔창 삽입 베트남어: bỏ lót giày → đặt lót giày (bỏ lót) 병기
- 재단(dập) → '재단'은 기존에 있어 "타발(펀칭) = dập = 冲裁"로 추가 (음성인식용 베트남어 dập 보강)

제외한 후보와 이유
- 재단·재단칼(철형)·스카이빙·버핑·성형(라스팅)·스트로벨·접착제 도포·압착·탈골·바리 제거(修边)·끈 끼우기·포장·UV 조사·오븐 건조·가류·열압착·패턴·인솔·라벨·보강재·폭싱 테이프·레이저 재단·합성피혁·EVA: 기존 사전에 있음
- 재봉기·분쇄기·로터리 사출기·트리밍기·버핑기·스카이빙 머신·세척기·가류 가마·열/냉 프레스기·부자재 재단기·폭싱 압출기·이색 열프레스: 설비라 금요일(설비) 주제로 보류
- 차광 보호구·용접 흄·방진 마스크·보호 장갑·아크 광·설비 보수 용접: 일요일(안전) 주제로 보류, 귀마개는 기존에 있음
- 发胶(đổ keo)·밑창 인쇄(in xoa đế)·摆放成型料(xếp liệu tấm)·mặt tẩy(인솔 커버): 뜻·표기 확신 부족
- 현장·검수·라인 작업·신발 공장·샘플실·완제품 창고·원부자재·수량 카운트·원자재 선별: 너무 일반적이거나 기존 항목과 겹침
- quai(스트랩)·simili·PU 가죽·가죽·밑창: 공정이 아닌 부위·자재이거나 기존에 있음

## 2026-12-24 (품질 불량·검사)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-23_2133.json) → 3개 성공, 후보 92개 → 기존 사전과 중복 제거·검토 후 15개 추가.

출처
- Quality Control Inspection for Footwear — https://www.youtube.com/watch?v=2NLxDo4CPbM (후보 23개 → 5개 채택; gemini-3.8-flash, 503 1회 후 성공)
- Footwear Quality Control — https://www.youtube.com/watch?v=VZi4gY0JIeo (후보 29개 → 4개 채택; gemini-3.8-flash)
- Quy trình các bước Final inspection - Hướng dẫn QA/QC kiểm xuất theo AQL — https://www.youtube.com/watch?v=IGJv_qsgplA (후보 40개 → 7개 채택; gemini-3.8-flash)

실패 영상
- Các lỗi ngoại quan trong tiếng Trung — https://www.youtube.com/watch?v=v54T-zA_nuI (gemini-3.8-flash·gemini-flash-latest 모두 503 과부하. 다른 3개가 성공해 재시도 안 함 → 다음 목요일에 다시 시도 가능. 제목의 '외관 불량(lỗi ngoại quan)'은 2NLxDo4CPbM의 'Visual and Workmanship' 근거와 함께 채택)

수정해서 넣은 것
- 출하 전 검사(装船前检验)·최종 검사(最终检验) 두 후보 → "출하 검사(최종 검사) = kiểm xuất" 한 줄, 중국어는 공장 표준 出货检验
- 인라인 검사 중국어: 在线检验 → 制程检验 (巡检)
- 검사 예약: 预约检验 → 预约验货, 베트남어 영상 표현 book kiểm 그대로
- 치명/중/경결점 세 후보 → 한 줄
- 접착제 자국(Vết keo dán / 胶印) → 본드 넘침 = lem keo = 溢胶 (현장 표현)
- 봉인 샘플 일본어: 封印サンプル → 封印見本
- 방미 패치 중국어: 防霉贴片 → 防霉片
- 실리카겔 베트남어: gói chống ẩm (hạt chống ẩm) 병기
- 카톤 스티커 중국어: 外箱贴标 → 外箱贴纸

제외한 후보와 이유
- 외박스·속박스·행택·오염·실밥·색상 차이·사이즈 측정·굴곡 테스트·접착 테스트·인장 강도·검침(금속 검출)·확인샘플(승인 샘플)·BOM·작업지시서·선심·월형·쉥크·토 라스팅·보강 테이프·신발끈·누벅·스웨이드·발췌검사: 기존 사전에 있음
- 셰이드 밴드(色差带)·목업(手板模型)·각종 카톤 형식(A식·텔레스코프·풀 오버랩)·칸막이·앵글 보호대·폴리백·접지 방법: 중국어 표기 확신 부족이거나 봉제·의류 포장 쪽 용어
- 쉬핑 마크(唛头)·메인 마크(正唛)·순중량/총중량·카톤 낙하 시험: 베트남어 현장 표현 확신 부족 또는 하루 15개 상한으로 보류
- 풀그레인·수정 가죽·웰트·경화제·열성형·인솔 보드: 자재·공정 주제이거나 기존 항목과 겹침
- 내광 견뢰도·은면 파열 시험·접착력 시험기·가죽 두께 게이지: 시험실 장비·전문 시험이라 보류(금요일 설비 주제 후보)
- 아웃솔 파손·힐 비대칭·수량 일치성·무작위 샘플링·검사 보고서 발행·합격 판정: 너무 일반적이거나 기존 '좌우 차이'·'발췌검사'·'합격'과 겹침

## 2026-12-25 (설비·공구·금형)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-24_2141.json) → 3개 성공, 후보 80개 + 12-23 후보 파일(2026-12-22_2133.json)에서 금요일로 보류했던 설비명 → 기존 사전과 중복 제거·검토 후 14개 추가.

출처
- Máy ép Đế Giày TPR Mâm Tròn 30 Khuôn / Thay Mới tủ điều khiển PLC — https://www.youtube.com/watch?v=MLgZocyMyQA (후보 31개 → 6개 채택: 로터리 사출기·형개/형체·제어반·온도 조절기·비상 정지; gemini-3.8-flash)
- 裕銘機械 後踵定型機 Backpart Molding Machine — https://www.youtube.com/watch?v=OIeyceJXMok (후보 10개 → 2개 채택: 뒤축 성형기·알루미늄 금형; gemini-flash-latest)
- TỪ VỰNG TIẾNG HÀN DỤNG CỤ CƠ KHÍ — https://www.youtube.com/watch?v=4csD8_wljZs (후보 41개 → 3개 채택: 에어 컴프레서·노기스·구리스; gemini-flash-latest)
- 12-23 보류분(Từ vựng tiếng Trung công việc sản xuất đế giày — https://www.youtube.com/watch?v=IUk3NZKlljc) → 4개 채택: 스카이빙기·버핑기·분쇄기·가류기

실패 영상
- Complete Shoe Making Machine, Shoe Production Assembly Line — https://www.youtube.com/watch?v=So-5WsM97uA (gemini 503 과부하 반복. 나머지 3개가 성공해 재시도 안 함)

수정해서 넣은 것
- 로터리 사출기 베트남어: 영상 자막 máy dĩa mâm tròn / 12-23 후보 máy đúc xoay vòng → 제목 표현 máy ép mâm tròn (máy mâm), 중국어 圆盘射出机(영상의 圆盘机 병기)
- 형체 중국어: 关模 → 현장 표준 合模. 한국어 '형체'는 '모양'과 혼동 표시
- 온도 조절기 일본어: 温調計 → 温度調節器
- 에어 컴프레서 중국어: 空气压缩机 → 현장 약칭 空压机
- 구리스 중국어: 润滑脂 → 현장 표현 黄油 (润滑脂) 병기
- 제어반: 전장 박스/제어반 → 제어반(전기 판넬)
- 백파트 성형기 → 뒤축 성형기(백파트 성형기), 일본어는 확신 부족으로 비움
- 분쇄기 중국어는 영상 표기 破碎机 그대로

제외한 후보와 이유
- 냉각 성형(冷定型)·열/냉 프레스기·압착기·재단기·레이저 재단기·오픈 롤·UV 조사기·드라이버·스패너·안전모·귀마개·안전화: 기존 '냉각(칠러)'·'열압착'·'냉압'·'압착'·'재단기' 등과 겹침
- 사출(bắn keo, 射料)·계량(lấy keo, 绞料)·석백(射退)·모위 사출량(bổ tĩnh): 베트남어·중국어 현장 표기 확신 부족
- 메인/보조 사출기(主机/副机)·PLC·터치스크린·입출력·시스템 설정·PS360 제어기·TPR/TPU 시스템: 기종 고유 화면 용어이거나 너무 일반적
- 전자접촉기·SSR·열선·유압 펌프: 전기 정비 전용, 오늘 15개 상한으로 보류
- 에어백(气袋)·외형 금형(外模)·십자 투영 위치결정·퀵 릴리스 장치: 특정 기종 설명 용어
- 공구함·칼·가위·망치·고무 망치·니퍼·펜치·볼트·너트·와셔·사포·그라인더·바이스·마이크로미터·줄자·작업대·페인트·붓·마스크·작업복: 너무 일반적이거나 신발 공정과 거리가 멂
- 트리밍기(máy dây viền)·폭싱 압출기·이색 열프레스·부자재 재단기·세척기·풀칠기: 베트남어 표기 확신 부족이거나 기존 공정 용어로 충분

## 2026-12-26 (생산관리·납기·회의·지시 표현)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-25_2157.json) → 2개 성공(gemini-3.8-flash 503 반복 후 gemini-flash-latest로 성공), 후보 57개 → 기존 사전과 중복 제거·검토 후 15개 추가.

출처
- Tiếng Trung Sinh quản - Quản lý sản xuất trong nhà xưởng — https://www.youtube.com/watch?v=-M4pFxxfBiM (후보 40개 → 10개 채택: 생관·진도·공정·이상·납기 지연·독촉·자주검사·시생산·협력사·효율; gemini-flash-latest)
- 【工廠幼幼班 Ep.04】生管與產線人員的關係？ — https://www.youtube.com/watch?v=_PWriD7JX8U (후보 17개 → 5개 채택: 재공·외주·생산 일보·작업 배정·생산능력; gemini-flash-latest)

실패 영상
- Các câu giao tiếp tiếng Trung trong công xưởng — https://www.youtube.com/watch?v=4isnNPqUYrQ (두 모델 모두 503 과부하)
- P3- 200 Câu Tiếng Hàn Cần Thiết tại Công xưởng — https://www.youtube.com/watch?v=ixEAwegnVv0 (두 모델 모두 503 과부하)
- 2개가 성공해 재시도 안 함 → 다음 토요일(회의·지시 문장) 후보로 다시 시도 가능

수정해서 넣은 것
- 공정 베트남어: quá trình → 현장 표준 công đoạn. 한국어 '공정'은 '공장'과 혼동 표시
- 진도 일본어: 進度 → 進捗
- 재공: 在制 → 在制品 (在制) 병기, 베트남어 hàng dở dang (bán thành phẩm)
- 외주 중국어: 外包에 신발 공장 현장 표현 外发 병기
- 생산능력: 영상 机台产能 / năng suất máy móc → 产能 / năng lực sản xuất (công suất). năng suất는 '생산성' 뜻이라 사용 안 함, 한국어 현장 약어 케파 병기
- 납기 이상(交期异常): 베트남어 후보 "ngày giao bất thường"이 부자연스러워 → 납기 지연 = chậm giao hàng (trễ hàng) = 交期延误 (交期异常)
- 독촉 중국어: 督促에 생관 현장 표현 跟催 병기
- 시생산: 试做 → 试产 (试做), 한국어 '시작품 제작' → 시생산
- 자체 검사 → 자주검사(자체 검사), 일본어 自主検査
- 작업 배정 일본어: 差立て만 남김

제외한 후보와 이유
- 납기(交期)·생산 일정(排程)·생산계획·일일 생산량·작업지시서(工单·制令·制造命令单)·대책·작업장(车间)·설비 정비(维修)·원자재(原物料): 기존 사전에 있음
- 담당·점검·실행·통제·최적화·확인·품질·기록·적시·처리·협의·협조·조율·책정·피드백(反映)·목표 달성·자재(物料)·개선: 너무 일반적인 말
- 정리(整理)·5S 관리: 일요일(5S) 주제로 보류
- 공정 흐름(流程)·보공표(报工单)·이동표(移转单)·바코드 스캔·자재창고 관리(仓管)·인력 배정(人力调派)·구매(采购)·생산 라인(产线)·인수인계(交办): 신발 공장 현장 표현 확신 부족이거나 기존 '재봉라인' 등과 겹침, 하루 15개 상한

## 2026-12-27 (안전·5S·일상 업무 대화)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-26_2128.json) → 4개 모두 성공(첫 영상은 gemini-3.8-flash 503 1회 후 재시도 성공), 후보 101개 → 기존 사전과 중복 제거·검토 후 15개 추가.

출처
- BÀI 16: AN TOÀN LAO ĐỘNG (Tiếng Trung công xưởng) — https://www.youtube.com/watch?v=Vqpmz8_aSic (후보 26개 → 3개 채택: 비상구·마스크·금연)
- Bài 16: An toàn và trang phục bảo hộ lao động - Tiếng Trung cấp tốc — https://www.youtube.com/watch?v=YLDNItru8yY (후보 32개 → 2개 채택: 조장·지정 위치. 비상구·마스크 근거 보강)
- Học tiếng Trung theo chủ đề: Khẩu hiệu an toàn lao động trong tiếng Trung — https://www.youtube.com/watch?v=eoq6Mefu-d8 (후보 15개 → 1개 채택: 안전제일)
- 精益生产 5S 管理介绍 — https://www.youtube.com/watch?v=bWiT_flSRnw (후보 28개 → 9개 채택: 5S 정리·정돈·청소·습관화·3정·지게차 통로·유해 물질·양품·폐기)

실패 영상
- 없음

수정해서 넣은 것
- 5S 정리/정돈/청소/습관화: 한국어 일상어 '정리·청소'와 구분되도록 '5S' 접두. 베트남어는 Gemini 후보 대신 베트남 5S 표준 용어(sàng lọc·sắp xếp·sạch sẽ·sẵn sàng)에 맞춤, 청소는 vệ sinh 병기. 정리↔정돈 혼동 표시
- 습관화 일본어 素養 계열 대신 躾
- 3정: 한국 3정(정품·정량·정위치)과 영상 三定(定位·定量·定容)이 셋째 항목이 달라 중국어는 三定만 기재. 베트남어 표기 확신 부족으로 비움
- 비상구 중국어: 영상 避难通道/避难方向 → 본토 공장 표지 표현 安全出口 (逃生通道)
- 유해 물질: 有毒材料 / vật liệu nguy hại → 有害物质 / chất độc hại (hóa chất độc hại)
- 금연 중국어: 禁止抽烟 → 표지 표준 禁止吸烟 (禁烟)
- 안전제일 베트남어: an toàn là trên hết (an toàn là số 1) 병기
- 지정 위치 일본어: 指定位置 → 所定の位置
- 폐기 베트남어: báo phế (phế phẩm), 양품 베트남어: hàng đạt (hàng tốt)

제외한 후보와 이유
- 안전모·장갑·귀마개·보안경·소화기·작업화(안전화)·이상: 기존 사전에 있음
- 5S 청결(清洁): 기존 '세척 = 清洁'과 중국어 중복
- 반제품(bán thành phẩm): 기존 '재공' 베트남어 병기와 중복. 재작업(返工)·불량품(不良品)·완제품: 기존 '재작업'·'불량'·'완제품 검사'와 겹침
- 보호복·작업복·유니폼·방진복·안전벨트(안전대)·샌들·슬리퍼: 신발 공장 현장 용어로 우선순위 낮거나 고소작업용
- 착용하다·벗다·예방하다·처리하다·해결하다·복종하다·명령·파견·정상·화재·소화하다·쓰레기통·청소 도구·표준화·안전·생산·품질: 너무 일반적인 말
- 수리(返修)·등급 하향 사용(降级使用)·용기 지정(定容)·위치/수량 지정·오염원(污垢源)·삼현 원칙(영상 표기 限地限物 오류): 한국어·베트남어 현장 표기 확신 부족
- 품질 표어(品质至上·不接收/不制造/不流出不合格产品)·节能·降耗·增效·废物: 표어 문장이거나 일반어
- 산업안전(劳动安全/安全生产)·보행 통로·제한 구역·5S 심사·원부자재·부품: 하루 15개 상한으로 보류

## 2026-12-28 (신발 부위·구조)
방식: 유튜브 링크 4개를 Gemini가 GitHub Actions에서 직접 분석(learn/candidates/2026-12-27_2142.json, 약 30분 소요) → 4개 모두 성공, 후보 89개 → 기존 사전과 중복 제거·검토 후 12개 추가.

출처
- The Anatomy of a Shoe Last. The long established UK industry terminologies. — https://www.youtube.com/watch?v=hzTykY5L4Fg (후보 32개 → 2개 채택: 힐 높이·발등; gemini-flash-latest)
- Số 3: Giới thiệu về thiết kế rập giày — https://www.youtube.com/watch?v=5hILJFMUFRk (후보 30개 → 4개 채택: 하이탑·갑피 부품·안감 부품·라스트 테이핑; gemini-3.8-flash)
- 基礎楦底版分解制成攀前幫機用的:中襯(鞋子中底版)開版分解方法 #003 — https://www.youtube.com/watch?v=Zj6YrrELBH8 (후보 10개 → 2개 채택: 인솔 보드·라스트 끼우기; gemini-3.8-flash)
- Khám phá cấu tạo của một đôi giày bóng đá — https://www.youtube.com/watch?v=YwBKr9_VAL4 (후보 17개 → 4개 채택: 분리형/일체형 설포·FG/SG 롱 스터드·TF 스터드; gemini-3.8-flash)

실패 영상
- 없음

수정해서 넣은 것
- 인솔 보드: 영상의 대만식 中衬 대신 본토 표준 中底板. 한국어 '중창 본' 대신 인솔 보드(인솔판), 기존 '인솔(깔창)'·'미드솔(중창)'과 혼동 표시. 베트남어 후보(lót trung / sườn đế)는 확신 부족으로 비움
- 라스트 끼우기: 후보 '라스트 삽입 / lồng phom' → 套楦만 채택, 베트남어 확신 부족으로 비움
- 힐 높이 베트남어: độ cao gót → chiều cao gót (độ cao gót) 병기
- 발등 일본어: 足甲 → 足の甲
- 하이탑: '하이탑 슈즈 / 부츠' → 하이탑(하이컷), 일본어 ハイカット
- 갑피/안감 부품 중국어: 里料部件 → 里布部件 (기존 '안감 = 里布'에 맞춤)
- 라스트 테이핑 중국어 楦面贴胶带: 현장 표현 확신 부족으로 비움
- 분리형/일체형 설포 중국어 独立鞋舌·一体式鞋舌: 현장 표기 확신 부족으로 비움
- 스터드: 한국어 '터프화 스터드' 등 설명형 표기 정리, 일본어 비움

제외한 후보와 이유
- 라스트·패턴·그레이딩(phóng size)·샘플·양산(大货)·갑피·설포·앞코·힐카운터·밑창·안창·깔창·중창·겉창·PU 가죽·천연가죽·봉제·라스팅(攀帮)·앞골(前帮机): 기존 사전에 있음 또는 같은 한국어 있음
- 라스트 세부 부위(페더라인·브레스트라인·프론트/백 콘·탑 플레인·힐 커브·웨지 각도·토 리시드·심블·V컷·뱀프 택·스프링 포인트·조인트 브레이크·트레드 포인트·크랭크·크라운·월·리지·백심 높이·힐 피치/거상고·힐시트): 영국식 라스트 설계 용어로 중국어·베트남어 후보 대부분이 직역·조어로 보여 확신 부족
- 전족부·토 스프링: 기존 항목과 겹침. 후족부: 중국어·한국어 현장 표기 불확실
- 신발 종류(펌프스·샌들·더비·옥스퍼드·모카신·운동화): 부위·구조 주제 밖이고 일반어
- 커팅 매트·패턴 나이프·디바이더·각도기·줄자·송곳·펀치·마스킹 테이프·투명 테이프·제화 잭: 금요일(설비·공구) 주제로 보류 또는 일반어
- 패턴 설계·수작업 설계·패턴 수정·패턴 세트·재봉 및 조립·갑피 설계·패턴지·면衬(인솔 커버)·중창 본·IC 밑창 무늬: 일반어이거나 표기 확신 부족
- 보강재 부품(chi tiết tăng cường): 기존 '보강재'와 겹침
