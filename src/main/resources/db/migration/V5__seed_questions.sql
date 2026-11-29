-- 질문 풀 초기 적재: 13개 분야 × 3개 수준 × 10개 = 390개 (source = PRESET)
-- 분야: CS 기초(OS, Network, DB, DataStructure, Algorithm), 언어(Java, Python, JavaScript, TypeScript, CppLang),
--       프레임워크(Spring, React, NodeJS). C++은 컬럼 값에 특수문자를 피하려고 CppLang으로 둔다
-- 수준: BEGINNER(입문) / ELEMENTARY(초급) / INTERMEDIATE(중급)
-- id는 26자 ULID 형식의 고정 문자열이다(시드 시각 기반 10자 + 해시 기반 16자). 한 번 적용한 뒤에는 이 파일을 수정하지 말고
-- 질문을 고치거나 추가할 때는 새 마이그레이션(V6 이후)을 만든다
-- evaluation_criteria: mustInclude(핵심 요소) / shouldInclude(추가 설명 요소) / commonMistakes(흔한 오류 패턴)

-- ============================================================
-- CS 기초 / OS / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY00SRTYN6V0A9SJ0DV9', 'OS', 'BEGINNER', 'PRESET', '프로세스와 스레드의 차이점을 설명하세요.', '{"mustInclude":["프로세스는 독립된 메모리 공간을 가짐","스레드는 같은 프로세스의 코드·데이터·힙을 공유","스레드마다 스택과 레지스터는 별도"],"shouldInclude":["생성·전환 비용 차이","한 스레드의 오류가 프로세스 전체에 영향"],"commonMistakes":["스레드가 프로세스보다 무겁다고 설명","스레드도 독립된 힙을 가진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY01BK60MD1BDQCQRFCF', 'OS', 'BEGINNER', 'PRESET', '운영체제란 무엇이고 어떤 역할을 하나요?', '{"mustInclude":["하드웨어와 응용 프로그램 사이의 중간 계층","CPU·메모리·저장장치 같은 자원 관리","사용하기 쉬운 추상화 제공"],"shouldInclude":["프로세스 관리와 파일 시스템","보안과 보호"],"commonMistakes":["운영체제를 화면(GUI) 프로그램으로만 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY021ZKGGQZR9VA8YQEF', 'OS', 'BEGINNER', 'PRESET', '커널 모드와 사용자 모드를 구분하는 이유는 무엇인가요?', '{"mustInclude":["특권 명령어를 커널만 실행하도록 보호","사용자 프로그램의 하드웨어·커널 영역 직접 접근 차단","시스템 콜로 커널 서비스 요청"],"shouldInclude":["모드 비트와 모드 전환","시스템 안정성과 보안"],"commonMistakes":["사용자 모드가 더 빠르기 때문이라고만 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY03Y9RD4W6G6YBSES8X', 'OS', 'BEGINNER', 'PRESET', '시스템 콜이란 무엇인가요?', '{"mustInclude":["사용자 프로그램이 커널 기능을 요청하는 인터페이스","호출 시 사용자 모드에서 커널 모드로 전환","파일·프로세스·네트워크 같은 자원 접근에 사용"],"shouldInclude":["open, read, write, fork 같은 예시","라이브러리 함수와의 관계"],"commonMistakes":["시스템 콜과 일반 함수 호출이 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY04X9KY6WNPAX02JWEK', 'OS', 'BEGINNER', 'PRESET', '인터럽트란 무엇이고 왜 필요한가요?', '{"mustInclude":["CPU에 이벤트 발생을 알리는 신호","CPU가 현재 작업을 중단하고 인터럽트 핸들러를 실행","폴링 없이 입출력 완료 등을 효율적으로 처리"],"shouldInclude":["하드웨어 인터럽트와 소프트웨어 인터럽트","처리 후 원래 작업 복귀"],"commonMistakes":["인터럽트를 오류(예외)와 같은 것으로만 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY05T3XFNWGF7H7VKEVX', 'OS', 'BEGINNER', 'PRESET', '프로세스의 상태 변화(생성, 준비, 실행, 대기, 종료)를 설명하세요.', '{"mustInclude":["준비 상태는 CPU 할당을 기다리는 상태","실행 상태는 CPU를 사용 중인 상태","대기 상태는 입출력 등 이벤트를 기다리는 상태"],"shouldInclude":["스케줄러에 의한 준비↔실행 전이","입출력 완료 시 대기→준비 전이"],"commonMistakes":["대기 상태에서 곧바로 실행 상태로 간다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY06R9QKPSJKX77V6ETH', 'OS', 'BEGINNER', 'PRESET', '동시성(concurrency)과 병렬성(parallelism)의 차이는 무엇인가요?', '{"mustInclude":["동시성은 여러 작업을 번갈아 진행해 동시에 처리하는 것처럼 보이는 것","병렬성은 여러 코어에서 실제로 동시에 실행하는 것","단일 코어에서도 동시성은 가능"],"shouldInclude":["시분할","멀티코어와의 관계"],"commonMistakes":["두 개념을 같은 뜻으로 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY07ZVP1SHX43G69QRRC', 'OS', 'BEGINNER', 'PRESET', '컨텍스트 스위칭이란 무엇인가요?', '{"mustInclude":["실행 중인 프로세스·스레드를 바꿀 때 상태를 저장하고 복원하는 작업","PCB(또는 TCB)에 레지스터와 프로그램 카운터 저장","전환 중에는 유용한 작업을 하지 못하는 오버헤드"],"shouldInclude":["캐시·TLB 효과 손실","스레드 전환이 프로세스 전환보다 가벼운 이유"],"commonMistakes":["컨텍스트 스위칭이 성능에 영향이 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0801007Y5PA2AZDJJP', 'OS', 'BEGINNER', 'PRESET', '스택과 힙 메모리 영역의 차이는 무엇인가요?', '{"mustInclude":["스택은 함수 호출 정보와 지역 변수를 저장하며 자동으로 해제","힙은 동적으로 할당하는 영역으로 프로그래머나 GC가 해제","스택은 크기가 제한적이고 할당이 빠름"],"shouldInclude":["스택 오버플로","메모리 누수는 힙에서 발생"],"commonMistakes":["힙이 스레드마다 따로 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY09ZEVP98S70KS00VGE', 'OS', 'BEGINNER', 'PRESET', '메모리 계층 구조(레지스터, 캐시, 메인 메모리, 디스크)와 그 이유를 설명하세요.', '{"mustInclude":["위로 갈수록 빠르고 작고 비쌈","아래로 갈수록 느리고 크고 저렴","지역성을 활용해 평균 접근 시간을 줄임"],"shouldInclude":["시간적·공간적 지역성","캐시 히트와 미스"],"commonMistakes":["모든 메모리가 같은 속도로 동작한다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / OS / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0AV7C6KDMHE6W6SYPK', 'OS', 'ELEMENTARY', 'PRESET', '교착 상태(deadlock)가 발생하는 4가지 조건과 해결 방법을 설명하세요.', '{"mustInclude":["상호 배제, 점유와 대기, 비선점, 순환 대기","네 조건이 모두 만족될 때 발생","한 조건을 깨는 예방, 회피, 탐지 후 복구"],"shouldInclude":["자원 할당 순서 정하기","은행원 알고리즘"],"commonMistakes":["네 조건 중 하나만 만족해도 발생한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0BQQ1S0D25HR8DARDA', 'OS', 'ELEMENTARY', 'PRESET', '뮤텍스와 세마포어의 차이는 무엇인가요?', '{"mustInclude":["뮤텍스는 한 번에 하나의 스레드만 임계 구역에 들어가는 상호 배제 도구","세마포어는 카운터로 동시 접근 가능한 수를 제한","뮤텍스는 락을 잡은 스레드가 해제"],"shouldInclude":["이진 세마포어","세마포어는 신호 전달(동기화)에도 사용"],"commonMistakes":["뮤텍스와 세마포어가 완전히 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0CFK7W46WVA432Z1BY', 'OS', 'ELEMENTARY', 'PRESET', 'CPU 스케줄링 알고리즘(FCFS, SJF, Round Robin, 우선순위)을 비교해 보세요.', '{"mustInclude":["FCFS는 도착 순서대로 처리하며 호위 효과가 발생","SJF는 평균 대기 시간이 최소지만 기아 가능","Round Robin은 시간 할당량으로 공평하게 분배"],"shouldInclude":["선점과 비선점","에이징으로 기아 방지"],"commonMistakes":["SJF가 항상 공평하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0DTAKC0KD8T46XNTQG', 'OS', 'ELEMENTARY', 'PRESET', '페이징과 세그멘테이션의 차이를 설명하세요.', '{"mustInclude":["페이징은 고정 크기 블록으로 나눔","세그멘테이션은 논리적 의미 단위(코드, 데이터, 스택)로 나눔","페이징은 내부 단편화, 세그멘테이션은 외부 단편화가 발생"],"shouldInclude":["페이지 테이블과 세그먼트 테이블","세그멘테이션 결합 방식"],"commonMistakes":["페이징이 외부 단편화를 일으킨다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0EAQ7JFKW5S5KFSRAK', 'OS', 'ELEMENTARY', 'PRESET', '가상 메모리란 무엇이고 페이지 폴트는 언제 발생하나요?', '{"mustInclude":["물리 메모리보다 큰 주소 공간을 제공하는 기법","필요한 페이지만 메모리에 올리는 요구 페이징","접근한 페이지가 메모리에 없을 때 페이지 폴트 발생"],"shouldInclude":["디스크 스왑 영역","페이지 폴트 처리 과정"],"commonMistakes":["가상 메모리가 디스크를 RAM처럼 빠르게 만든다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0F4XAYCVFCV94AX2PT', 'OS', 'ELEMENTARY', 'PRESET', '페이지 교체 알고리즘(FIFO, LRU, Optimal)을 설명하고 비교하세요.', '{"mustInclude":["FIFO는 가장 먼저 들어온 페이지를 교체","LRU는 가장 오래 사용하지 않은 페이지를 교체","Optimal은 앞으로 가장 오래 쓰이지 않을 페이지를 교체해 최적이지만 구현 불가"],"shouldInclude":["FIFO의 Belady 모순","LRU 근사 구현"],"commonMistakes":["Optimal 알고리즘을 실제로 구현할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0G19EZRHN4ZWQ1Z13D', 'OS', 'ELEMENTARY', 'PRESET', '블로킹/논블로킹과 동기/비동기의 차이를 설명하세요.', '{"mustInclude":["블로킹은 호출한 쪽이 결과가 나올 때까지 기다림","논블로킹은 즉시 반환","동기/비동기는 결과를 누가 확인하느냐(완료 통지)의 관점"],"shouldInclude":["I/O 멀티플렉싱","네 가지 조합 예시"],"commonMistakes":["동기와 블로킹을 항상 같은 뜻으로 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0H6JQG3EBPQQVX6NF2', 'OS', 'ELEMENTARY', 'PRESET', '프로세스 간 통신(IPC) 방법에는 어떤 것들이 있나요?', '{"mustInclude":["파이프, 메시지 큐, 공유 메모리, 소켓, 시그널","프로세스는 메모리가 분리되어 통신 수단이 필요","공유 메모리는 빠르지만 동기화가 필요"],"shouldInclude":["파이프와 이름 있는 파이프","각 방식의 장단점"],"commonMistakes":["프로세스끼리 변수를 그냥 공유할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0JN15771SN4FTEC8QP', 'OS', 'ELEMENTARY', 'PRESET', '경쟁 상태(race condition)와 임계 구역(critical section)을 설명하세요.', '{"mustInclude":["공유 자원에 여러 스레드가 동시에 접근해 실행 순서에 따라 결과가 달라지는 상황","임계 구역은 공유 자원에 접근하는 코드 영역","상호 배제로 임계 구역을 보호"],"shouldInclude":["락, 원자적 연산","상호 배제·진행·한정 대기 조건"],"commonMistakes":["읽기만 해도 항상 경쟁 상태가 생긴다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0KQ128BY8YS2CMRDW8', 'OS', 'ELEMENTARY', 'PRESET', '내부 단편화와 외부 단편화의 차이는 무엇인가요?', '{"mustInclude":["내부 단편화는 할당된 블록 안에서 남는 낭비 공간","외부 단편화는 전체 여유는 충분하지만 연속된 공간이 없어 할당 불가","압축과 페이징으로 완화"],"shouldInclude":["고정·가변 분할 방식","첫 적합/최적 적합"],"commonMistakes":["두 단편화가 같은 현상이라고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / OS / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0MJNG991WD6TMRD8H5', 'OS', 'INTERMEDIATE', 'PRESET', '스레싱(thrashing)이란 무엇이고 어떻게 해결하나요?', '{"mustInclude":["프로세스 수가 많아 페이지 폴트가 급증하고 CPU 이용률이 떨어지는 현상","필요한 페이지 집합이 물리 메모리보다 클 때 발생","워킹셋 모델이나 페이지 폴트 빈도 조절, 멀티프로그래밍 정도 감소"],"shouldInclude":["지역성과 워킹셋","메모리 증설"],"commonMistakes":["다중 프로그래밍을 늘리면 항상 CPU 이용률이 오른다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0NN7SKY816EGXF2S2B', 'OS', 'INTERMEDIATE', 'PRESET', 'TLB는 무엇이고 주소 변환 과정에서 어떤 역할을 하나요?', '{"mustInclude":["페이지 테이블 항목을 캐싱하는 하드웨어 캐시","TLB 히트 시 메모리 접근 1번으로 변환","TLB 미스 시 페이지 테이블을 조회"],"shouldInclude":["컨텍스트 스위칭 시 TLB 플러시나 ASID","유효 접근 시간 계산"],"commonMistakes":["TLB가 데이터를 캐싱한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0P0650RK0KCC1WKR6S', 'OS', 'INTERMEDIATE', 'PRESET', '사용자 수준 스레드와 커널 수준 스레드의 차이를 설명하세요.', '{"mustInclude":["사용자 수준 스레드는 라이브러리가 관리해 전환이 빠름","커널 수준 스레드는 커널이 스케줄링해 멀티코어를 활용","사용자 수준 스레드는 하나가 블로킹되면 전체가 블로킹될 수 있음"],"shouldInclude":["다대일·일대일·다대다 모델","Java 스레드와 가상 스레드"],"commonMistakes":["사용자 수준 스레드도 멀티코어를 자동으로 활용한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0QJA0CPZMA40R5PWJV', 'OS', 'INTERMEDIATE', 'PRESET', '멀티레벨 피드백 큐(MLFQ)와 기아, 에이징의 관계를 설명하세요.', '{"mustInclude":["여러 우선순위 큐를 두고 CPU 사용 패턴에 따라 큐를 이동","짧은 작업과 대화형 작업을 우대","오래 기다린 작업의 우선순위를 올리는 에이징으로 기아 방지"],"shouldInclude":["시간 할당량 차등","우선순위 부스트"],"commonMistakes":["우선순위 스케줄링은 기아가 발생하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0R48JQEFHAQ628H6VX', 'OS', 'INTERMEDIATE', 'PRESET', '스핀락과 뮤텍스는 각각 언제 사용하나요?', '{"mustInclude":["스핀락은 락을 얻을 때까지 반복 확인(바쁜 대기)","뮤텍스는 락을 못 얻으면 잠들어 CPU를 양보","임계 구역이 매우 짧고 멀티코어일 때 스핀락이 유리"],"shouldInclude":["컨텍스트 스위칭 비용과의 비교","단일 코어에서 스핀락의 문제"],"commonMistakes":["스핀락이 항상 뮤텍스보다 빠르다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0S8G6S2J9X6J8WTV25', 'OS', 'INTERMEDIATE', 'PRESET', '은행원 알고리즘으로 교착 상태를 어떻게 회피하나요?', '{"mustInclude":["안전 상태에서만 자원 요청을 승인","각 프로세스의 최대 요구량과 현재 할당량, 가용 자원을 사용","안전 순서가 존재하는지 검사"],"shouldInclude":["불안전 상태가 곧 교착 상태는 아님","현실적 한계(최대 요구량 사전 파악)"],"commonMistakes":["불안전 상태이면 반드시 교착 상태라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0TK9N3R6B954J4DPGW', 'OS', 'INTERMEDIATE', 'PRESET', 'fork와 Copy-on-Write를 설명하세요.', '{"mustInclude":["fork는 부모 프로세스를 복제해 자식 프로세스를 만듦","Copy-on-Write는 쓰기 전까지 페이지를 공유","쓰기 시점에 해당 페이지만 복사해 비용 절감"],"shouldInclude":["fork 직후 exec 패턴","페이지 테이블의 읽기 전용 표시"],"commonMistakes":["fork가 즉시 메모리 전체를 복사한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0VPWA37D81Q9NMZSW1', 'OS', 'INTERMEDIATE', 'PRESET', '다단계(계층적) 페이지 테이블을 쓰는 이유는 무엇인가요?', '{"mustInclude":["단일 페이지 테이블은 주소 공간이 크면 메모리를 많이 차지","사용하지 않는 영역의 하위 테이블은 만들지 않아 공간 절약","대신 주소 변환 시 메모리 접근이 늘어 TLB가 중요"],"shouldInclude":["역 페이지 테이블","64비트 환경의 필요성"],"commonMistakes":["다단계 페이지 테이블이 변환을 더 빠르게 만든다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0W2T2EKXPA75T39DFM', 'OS', 'INTERMEDIATE', 'PRESET', '우선순위 역전(priority inversion)이란 무엇이고 어떻게 해결하나요?', '{"mustInclude":["낮은 우선순위 작업이 락을 쥐어 높은 우선순위 작업이 기다리는 현상","중간 우선순위 작업이 낮은 작업을 선점하면 더 오래 지연","우선순위 상속이나 우선순위 올림 프로토콜로 해결"],"shouldInclude":["화성 탐사선 사례","실시간 시스템에서의 중요성"],"commonMistakes":["높은 우선순위 작업은 항상 먼저 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0XRZA3BB3DHGD1EB6Z', 'OS', 'INTERMEDIATE', 'PRESET', '저널링 파일 시스템은 어떻게 일관성을 보장하나요?', '{"mustInclude":["변경 내용을 저널(로그)에 먼저 기록한 뒤 실제 위치에 반영","장애 후 저널을 재생해 커밋된 변경을 반영하고, 커밋되지 않은 기록은 폐기해 일관성 복구","fsck 전체 검사보다 복구 시간이 짧음"],"shouldInclude":["메타데이터 저널링과 데이터 저널링","쓰기 선행 로그와의 유사성"],"commonMistakes":["저널링이 데이터 손실을 완전히 없앤다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / Network / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0YJT93XRA6YT4WHXPX', 'Network', 'BEGINNER', 'PRESET', 'OSI 7계층과 TCP/IP 4계층을 설명하세요.', '{"mustInclude":["물리·데이터링크·네트워크·전송·세션·표현·응용 계층","TCP/IP는 링크·인터넷·전송·응용 계층","각 계층이 맡는 역할을 분리해 독립적으로 발전"],"shouldInclude":["계층별 대표 프로토콜","캡슐화와 역캡슐화"],"commonMistakes":["OSI와 TCP/IP가 같은 계층 수라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY0Z6RPT9NJ9N274AVCH', 'Network', 'BEGINNER', 'PRESET', 'TCP와 UDP의 차이점을 설명하세요.', '{"mustInclude":["TCP는 연결 지향이며 신뢰성과 순서를 보장","UDP는 비연결형이며 빠르지만 신뢰성을 보장하지 않음","TCP는 흐름·혼잡 제어 제공"],"shouldInclude":["UDP가 쓰이는 예(스트리밍, DNS, 게임)","헤더 크기 차이"],"commonMistakes":["UDP는 데이터를 절대 보내지 못한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY10VNZDG51FRM78FRD1', 'Network', 'BEGINNER', 'PRESET', 'IP 주소와 포트 번호는 각각 무엇을 식별하나요?', '{"mustInclude":["IP 주소는 네트워크상의 호스트를 식별","포트 번호는 호스트 안의 프로세스(서비스)를 식별","소켓은 IP와 포트의 조합"],"shouldInclude":["잘 알려진 포트(80, 443)","출발지와 목적지 포트"],"commonMistakes":["포트가 컴퓨터 자체를 식별한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY11Z29NAPGWA14MDXMD', 'Network', 'BEGINNER', 'PRESET', 'HTTP와 HTTPS의 차이는 무엇인가요?', '{"mustInclude":["HTTP는 평문으로 통신해 도청·변조 위험","HTTPS는 TLS로 암호화와 서버 인증, 무결성 제공","기본 포트는 HTTP 80, HTTPS 443"],"shouldInclude":["인증서와 인증기관","중간자 공격 방지"],"commonMistakes":["HTTPS가 서버를 해킹으로부터 완전히 보호한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY122PPNSADCV5TAK7WZ', 'Network', 'BEGINNER', 'PRESET', 'DNS는 무엇이고 어떻게 동작하나요?', '{"mustInclude":["도메인 이름을 IP 주소로 변환하는 분산 시스템","로컬 캐시, 재귀 리졸버, 루트·TLD·권한 네임서버 순으로 조회","캐싱과 TTL로 응답 속도 향상"],"shouldInclude":["A, CNAME, MX 레코드","hosts 파일"],"commonMistakes":["DNS가 웹 페이지 내용을 전달한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY13BHE42YTDT09A7FNY', 'Network', 'BEGINNER', 'PRESET', 'GET과 POST 메서드의 차이는 무엇인가요?', '{"mustInclude":["GET은 리소스 조회이며 안전하고 멱등","POST는 리소스 생성이나 처리 요청으로 본문에 데이터를 담음","GET은 URL(쿼리 스트링)에 데이터를 담아 길이·노출 제한"],"shouldInclude":["캐싱 가능 여부","PUT, DELETE 등 다른 메서드"],"commonMistakes":["POST를 쓰면 데이터가 암호화된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY14T79Y55124ECTN0PF', 'Network', 'BEGINNER', 'PRESET', 'HTTP 상태 코드 2xx, 3xx, 4xx, 5xx의 의미를 설명하세요.', '{"mustInclude":["2xx는 성공, 3xx는 리다이렉션","4xx는 클라이언트 오류, 5xx는 서버 오류","200, 301, 404, 500 같은 대표 코드"],"shouldInclude":["401과 403의 차이","201 Created"],"commonMistakes":["4xx가 서버 장애를 뜻한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY15QEKWWE5MB34KGKZ8', 'Network', 'BEGINNER', 'PRESET', '쿠키와 세션의 차이는 무엇인가요?', '{"mustInclude":["쿠키는 클라이언트(브라우저)에 저장되는 작은 데이터","세션은 서버에 상태를 저장하고 세션 ID만 클라이언트에 전달","HTTP가 무상태라 상태 유지에 사용"],"shouldInclude":["보안(HttpOnly, Secure)","세션 저장소 확장 문제"],"commonMistakes":["세션 데이터가 쿠키에 모두 저장된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY16NE14FD2M7QMVWYPX', 'Network', 'BEGINNER', 'PRESET', '라우터와 스위치의 차이는 무엇인가요?', '{"mustInclude":["스위치는 MAC 주소로 같은 네트워크 안에서 프레임을 전달(2계층)","라우터는 IP 주소로 서로 다른 네트워크 간 패킷을 전달(3계층)","라우팅 테이블 사용"],"shouldInclude":["허브와의 차이","게이트웨이"],"commonMistakes":["스위치와 라우터가 같은 장비라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1725N4SZCF9801RNT0', 'Network', 'BEGINNER', 'PRESET', '브라우저 주소창에 URL을 입력하면 어떤 일이 일어나나요?', '{"mustInclude":["DNS 조회로 IP 주소 획득","TCP 연결(TLS 핸드셰이크) 후 HTTP 요청 전송","서버 응답을 받아 브라우저가 렌더링"],"shouldInclude":["캐시 확인","추가 리소스 요청"],"commonMistakes":["DNS 조회 없이 바로 서버에 접속한다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / Network / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY18E33JQCKRZAXM8AM0', 'Network', 'ELEMENTARY', 'PRESET', 'TCP 3-way handshake와 4-way handshake를 설명하세요.', '{"mustInclude":["3-way는 SYN, SYN+ACK, ACK로 연결 수립","4-way는 FIN, ACK, FIN, ACK로 연결 종료","양방향 통신 상태와 초기 시퀀스 번호를 동기화"],"shouldInclude":["TIME_WAIT 상태","연결 종료가 4단계인 이유(반닫힘)"],"commonMistakes":["3-way가 연결 종료 과정이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY198ABJEQP4478MXYHQ', 'Network', 'ELEMENTARY', 'PRESET', 'TCP의 흐름 제어와 혼잡 제어의 차이를 설명하세요.', '{"mustInclude":["흐름 제어는 수신자의 처리 속도에 맞춰 송신 속도를 조절(윈도우)","혼잡 제어는 네트워크 혼잡을 줄이려고 송신량을 조절","슬라이딩 윈도우와 혼잡 윈도우"],"shouldInclude":["슬로 스타트, 혼잡 회피","수신 윈도우"],"commonMistakes":["두 제어가 같은 목적이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1AFAC0HEZER5MBKJKX', 'Network', 'ELEMENTARY', 'PRESET', 'HTTP/1.1, HTTP/2, HTTP/3의 차이를 설명하세요.', '{"mustInclude":["HTTP/1.1은 Keep-Alive로 연결을 재사용하지만 한 연결에서 요청이 순서대로 처리되는 HOL(Head-of-Line) 블로킹 문제","HTTP/2는 하나의 연결에서 멀티플렉싱과 헤더 압축","HTTP/3는 TCP 대신 QUIC(UDP) 사용"],"shouldInclude":["서버 푸시","TCP 수준 HOL 블로킹 해소"],"commonMistakes":["HTTP/2가 UDP 기반이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1BJ3W33AD1YNBZ78R2', 'Network', 'ELEMENTARY', 'PRESET', 'HTTPS의 TLS 핸드셰이크 과정을 설명하세요.', '{"mustInclude":["서버 인증서로 서버 신원 확인","비대칭 키로 세션 키를 안전하게 교환","이후 데이터는 대칭 키로 암호화"],"shouldInclude":["인증서 체인 검증","대칭과 비대칭 암호화를 함께 쓰는 이유"],"commonMistakes":["모든 데이터를 비대칭 키로 암호화한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1CMBFPWRG7HFEB37RG', 'Network', 'ELEMENTARY', 'PRESET', 'REST API란 무엇이고 어떤 원칙을 가지나요?', '{"mustInclude":["자원을 URI로 표현하고 HTTP 메서드로 행위를 표현","무상태성(Stateless)","일관된 인터페이스와 표현(JSON 등) 사용"],"shouldInclude":["캐시 가능성","계층화된 구조"],"commonMistakes":["REST가 반드시 JSON만 써야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1D9HTG7S8SCTYRCGEY', 'Network', 'ELEMENTARY', 'PRESET', 'CORS는 무엇이고 왜 필요한가요?', '{"mustInclude":["다른 출처로의 요청을 제한하는 브라우저의 동일 출처 정책을 안전하게 완화","서버가 Access-Control-Allow-Origin 등 헤더로 허용 출처를 지정","출처는 프로토콜·도메인·포트의 조합"],"shouldInclude":["Preflight 요청(OPTIONS)","쿠키 포함 요청 시 설정"],"commonMistakes":["CORS는 서버가 아닌 클라이언트 코드만으로 해결된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1E3NT96N6ENT0TGFQY', 'Network', 'ELEMENTARY', 'PRESET', '로드 밸런서는 무엇이고 어떤 방식으로 분산하나요?', '{"mustInclude":["여러 서버에 요청을 나누어 부하를 분산","라운드 로빈, 최소 연결, IP 해시 등의 방식","헬스 체크로 장애 서버를 제외"],"shouldInclude":["L4와 L7 로드 밸런서","세션 고정"],"commonMistakes":["로드 밸런서가 서버 성능 자체를 높인다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1FVZ3P0G99DMHC17H1', 'Network', 'ELEMENTARY', 'PRESET', '프록시와 리버스 프록시의 차이를 설명하세요.', '{"mustInclude":["프록시는 클라이언트를 대신해 서버에 요청","리버스 프록시는 서버 앞에서 클라이언트 요청을 대신 받아 전달","캐싱, 보안, 로드 밸런싱, SSL 종료에 활용"],"shouldInclude":["Nginx 사례","원본 서버 IP 은닉"],"commonMistakes":["둘 다 클라이언트 쪽에 위치한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1G7JY3ZX3P78VDAMFJ', 'Network', 'ELEMENTARY', 'PRESET', '서브넷 마스크와 CIDR 표기를 설명하세요.', '{"mustInclude":["서브넷 마스크는 IP에서 네트워크 부분과 호스트 부분을 구분","CIDR은 192.168.0.0/24처럼 접두사 길이로 표기","/24는 앞 24비트가 네트워크"],"shouldInclude":["호스트 수 계산","사설 IP 대역"],"commonMistakes":["서브넷 마스크가 공인 IP를 숨긴다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1HQKTK4Q78323P59QY', 'Network', 'ELEMENTARY', 'PRESET', 'ARP와 NAT는 각각 무엇인가요?', '{"mustInclude":["ARP는 IP 주소로 MAC 주소를 찾는 프로토콜","NAT는 사설 IP와 공인 IP를 변환","NAT로 IP 주소 절약과 내부 망 은닉"],"shouldInclude":["ARP 캐시와 브로드캐스트","포트 기반 변환(PAT)"],"commonMistakes":["ARP가 도메인을 IP로 바꾼다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / Network / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1JZJTRQRS5PFNRDZDG', 'Network', 'INTERMEDIATE', 'PRESET', 'TCP의 혼잡 제어 알고리즘(슬로 스타트, 혼잡 회피, 빠른 재전송, 빠른 회복)을 설명하세요.', '{"mustInclude":["슬로 스타트는 윈도우를 지수적으로 증가","임계값 이후 혼잡 회피에서 선형 증가","중복 ACK로 빠른 재전송과 빠른 회복"],"shouldInclude":["타임아웃 시 윈도우 초기화","AIMD"],"commonMistakes":["패킷 손실 시 항상 윈도우를 1로 줄인다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1KVAR9WPZEY1WR1DBV', 'Network', 'INTERMEDIATE', 'PRESET', 'QUIC은 TCP의 어떤 문제를 해결하나요?', '{"mustInclude":["TCP의 HOL 블로킹을 스트림별 독립 전달로 해결","연결 설정과 TLS 핸드셰이크를 결합해 지연 감소","연결 ID로 네트워크가 바뀌어도 연결 유지"],"shouldInclude":["UDP 위에서 신뢰성 구현","사용자 공간 구현의 장점"],"commonMistakes":["QUIC이 신뢰성을 포기했다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1M9Q0STN35YHQXRK91', 'Network', 'INTERMEDIATE', 'PRESET', 'TCP 연결에서 TIME_WAIT 상태가 필요한 이유는 무엇인가요?', '{"mustInclude":["마지막 ACK 유실 시 상대의 FIN 재전송에 응답하기 위해","이전 연결의 지연된 패킷이 새 연결에 섞이는 것을 방지","일반적으로 2MSL 동안 유지"],"shouldInclude":["대량 TIME_WAIT 문제와 포트 고갈","SO_REUSEADDR"],"commonMistakes":["TIME_WAIT가 불필요한 상태라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1NRTQ7AGVQP2X2RBAD', 'Network', 'INTERMEDIATE', 'PRESET', '웹소켓, SSE, 롱 폴링의 차이와 사용 사례를 설명하세요.', '{"mustInclude":["웹소켓은 하나의 연결에서 양방향 실시간 통신","SSE는 서버에서 클라이언트로의 단방향 스트림(HTTP)","롱 폴링은 응답을 지연시켜 푸시처럼 보이게 하는 방식"],"shouldInclude":["프록시·로드 밸런서 환경 주의점","재연결과 하트비트"],"commonMistakes":["웹소켓이 HTTP 요청마다 새로 연결한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1PYWQS1VF665GSVG7C', 'Network', 'INTERMEDIATE', 'PRESET', 'HTTP 캐싱(Cache-Control, ETag, Last-Modified)은 어떻게 동작하나요?', '{"mustInclude":["Cache-Control로 캐시 가능 여부와 유효 시간 지정","ETag/Last-Modified로 조건부 요청(If-None-Match)","변경이 없으면 304 Not Modified로 본문 생략"],"shouldInclude":["no-cache와 no-store의 차이","CDN 캐시"],"commonMistakes":["no-cache가 캐시를 아예 저장하지 않는 것이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1Q2N15W4MCSVNG676A', 'Network', 'INTERMEDIATE', 'PRESET', 'JWT 기반 인증과 세션 기반 인증을 비교해 보세요.', '{"mustInclude":["세션은 서버가 상태를 저장하고 JWT는 토큰 자체에 정보를 담는 무상태 방식","JWT는 서버 확장에 유리하지만 즉시 폐기가 어려움","토큰 탈취 대비 만료 시간·리프레시 토큰·저장 위치 고려"],"shouldInclude":["서명 검증과 알고리즘 주의","쿠키 HttpOnly와 XSS/CSRF"],"commonMistakes":["JWT는 암호화되어 있어 내용이 보이지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1RB8RNRK6JVREZJBT6', 'Network', 'INTERMEDIATE', 'PRESET', 'CSRF와 XSS는 무엇이고 각각 어떻게 방어하나요?', '{"mustInclude":["XSS는 악성 스크립트가 사용자 브라우저에서 실행되는 공격","CSRF는 로그인된 사용자의 권한으로 원치 않는 요청을 보내게 하는 공격","XSS는 출력 이스케이프·CSP, CSRF는 SameSite 쿠키·CSRF 토큰으로 방어"],"shouldInclude":["HttpOnly 쿠키","Origin/Referer 검증"],"commonMistakes":["두 공격이 같은 것이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1SD7QXJW685K8VXW9J', 'Network', 'INTERMEDIATE', 'PRESET', 'L4와 L7 로드 밸런서의 차이와 선택 기준을 설명하세요.', '{"mustInclude":["L4는 IP·포트 기반으로 빠르게 분산","L7은 HTTP 헤더·경로·쿠키 기반의 세밀한 라우팅","L7은 부하가 크지만 SSL 종료와 콘텐츠 기반 분산 가능"],"shouldInclude":["세션 고정","헬스 체크와 장애 전환"],"commonMistakes":["L7이 항상 L4보다 빠르다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1TJV0QB0JMWYG0Q58D', 'Network', 'INTERMEDIATE', 'PRESET', 'CDN은 어떻게 동작하고 어떤 이점이 있나요?', '{"mustInclude":["전 세계 엣지 서버에 콘텐츠를 캐싱해 사용자와 가까운 곳에서 응답","원본 서버 부하와 지연 시간 감소","캐시 무효화(Purge)와 TTL 관리 필요"],"shouldInclude":["Anycast나 DNS 기반 라우팅","정적·동적 콘텐츠 처리"],"commonMistakes":["CDN이 동적 데이터를 항상 실시간 반영한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1V3DD7MFK2XY4ECE82', 'Network', 'INTERMEDIATE', 'PRESET', '멱등성(idempotency)이란 무엇이고 HTTP 메서드와 어떤 관련이 있나요?', '{"mustInclude":["같은 요청을 여러 번 보내도 결과(서버 상태)가 같은 성질","GET, PUT, DELETE는 멱등이고 POST는 일반적으로 멱등이 아님","네트워크 재시도 시 중복 처리를 막기 위해 중요"],"shouldInclude":["Idempotency-Key 패턴","안전한 메서드와의 차이"],"commonMistakes":["DELETE는 두 번 호출하면 항상 오류라서 멱등이 아니라고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / DB / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1W0Q48AQN6WFS5V44R', 'DB', 'BEGINNER', 'PRESET', '관계형 데이터베이스(RDBMS)란 무엇인가요?', '{"mustInclude":["데이터를 테이블(행과 열)로 저장","테이블 간 관계를 키로 표현","SQL로 데이터를 조회·조작"],"shouldInclude":["스키마와 정합성","NoSQL과의 차이"],"commonMistakes":["관계형 DB가 파일 시스템과 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1XH55X3XYYGG9ZKQ4V', 'DB', 'BEGINNER', 'PRESET', '기본키(Primary Key)와 외래키(Foreign Key)를 설명하세요.', '{"mustInclude":["기본키는 행을 유일하게 식별하며 NULL과 중복이 불가","외래키는 다른 테이블의 기본키를 참조해 관계를 표현","참조 무결성을 보장"],"shouldInclude":["후보키와 대체키","ON DELETE 옵션"],"commonMistakes":["기본키가 NULL을 가질 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1YW4WJXEFW4JGNQ2RX', 'DB', 'BEGINNER', 'PRESET', 'SQL의 DDL, DML, DCL의 차이는 무엇인가요?', '{"mustInclude":["DDL은 구조 정의(CREATE, ALTER, DROP)","DML은 데이터 조작(SELECT, INSERT, UPDATE, DELETE)","DCL은 권한 제어(GRANT, REVOKE)"],"shouldInclude":["TCL(COMMIT, ROLLBACK)","일부 DBMS(MySQL, Oracle)에서 DDL은 암묵적 커밋"],"commonMistakes":["SELECT가 DDL이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY1ZC49H71GXR5JJ9Q8E', 'DB', 'BEGINNER', 'PRESET', 'INNER JOIN과 LEFT JOIN의 차이를 설명하세요.', '{"mustInclude":["INNER JOIN은 양쪽에 모두 매칭되는 행만 반환","LEFT JOIN은 왼쪽 테이블의 모든 행과 매칭되는 오른쪽 행을 반환","매칭이 없으면 오른쪽 컬럼은 NULL"],"shouldInclude":["RIGHT JOIN, FULL OUTER JOIN","ON 조건과 WHERE 조건의 위치 차이"],"commonMistakes":["LEFT JOIN이 두 테이블의 교집합만 반환한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY207K6HHFNV3EAEXG17', 'DB', 'BEGINNER', 'PRESET', '인덱스란 무엇이고 왜 사용하나요?', '{"mustInclude":["검색 속도를 높이기 위한 별도의 자료구조","책의 색인처럼 원하는 행을 빠르게 찾음","쓰기 시 인덱스도 갱신되어 비용이 증가"],"shouldInclude":["B-Tree 인덱스","저장 공간 추가 사용"],"commonMistakes":["인덱스를 많이 만들수록 항상 빨라진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY21QR9EW2JCRVRQ2PSP', 'DB', 'BEGINNER', 'PRESET', '트랜잭션이란 무엇이고 ACID는 무엇인가요?', '{"mustInclude":["하나의 논리적 작업 단위로 전부 성공하거나 전부 실패","원자성, 일관성, 격리성, 지속성","COMMIT과 ROLLBACK"],"shouldInclude":["계좌 이체 예시","각 속성을 보장하는 방법"],"commonMistakes":["트랜잭션의 일부만 반영될 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY22EGRR2MASJ61YD92F', 'DB', 'BEGINNER', 'PRESET', '정규화란 무엇이고 왜 하나요?', '{"mustInclude":["데이터 중복을 줄이고 이상 현상(삽입·갱신·삭제)을 방지","테이블을 분리하고 관계로 연결","1NF, 2NF, 3NF 단계"],"shouldInclude":["이상 현상 예시","과도한 정규화의 JOIN 비용"],"commonMistakes":["정규화하면 항상 조회가 빨라진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY23EJB91AXF0Z9ZERWT', 'DB', 'BEGINNER', 'PRESET', 'GROUP BY와 HAVING은 무엇이고 WHERE와 어떻게 다른가요?', '{"mustInclude":["GROUP BY는 컬럼 값별로 행을 묶어 집계","WHERE는 그룹화 전에 행을 필터링","HAVING은 그룹화한 결과를 필터링"],"shouldInclude":["집계 함수(COUNT, SUM, AVG)","SQL 실행 순서"],"commonMistakes":["HAVING과 WHERE가 항상 바꿔 쓸 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY24P4DBPWN4Z3QY37TZ', 'DB', 'BEGINNER', 'PRESET', 'DELETE, TRUNCATE, DROP의 차이는 무엇인가요?', '{"mustInclude":["DELETE는 조건에 맞는 행을 삭제하며 롤백 가능","TRUNCATE는 모든 행을 빠르게 삭제하고 구조는 유지","DROP은 테이블 자체를 삭제"],"shouldInclude":["로그와 속도 차이","WHERE 사용 가능 여부"],"commonMistakes":["TRUNCATE가 테이블 구조까지 삭제한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY25JP9Y3B79AXJ5DQ5S', 'DB', 'BEGINNER', 'PRESET', 'SQL과 NoSQL의 차이는 무엇인가요?', '{"mustInclude":["SQL은 정해진 스키마와 관계, 트랜잭션에 강함","NoSQL은 유연한 스키마와 수평 확장에 유리","문서·키-값·컬럼·그래프 등 유형"],"shouldInclude":["사용 사례에 따른 선택","일관성과 가용성의 트레이드오프"],"commonMistakes":["NoSQL은 트랜잭션을 절대 지원하지 않는다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / DB / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY266MH4B4ZJJPS501ZY', 'DB', 'ELEMENTARY', 'PRESET', '트랜잭션 격리 수준(READ UNCOMMITTED ~ SERIALIZABLE)과 각 수준에서 발생하는 문제를 설명하세요.', '{"mustInclude":["Dirty Read, Non-Repeatable Read, Phantom Read","격리 수준이 높을수록 일관성은 좋아지고 동시성은 낮아짐","READ COMMITTED, REPEATABLE READ, SERIALIZABLE의 차이"],"shouldInclude":["DBMS별 기본 격리 수준","MVCC"],"commonMistakes":["격리 수준이 높을수록 항상 성능이 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY27ZZ5ZEB2MB306MXNB', 'DB', 'ELEMENTARY', 'PRESET', '인덱스의 자료구조인 B-Tree를 설명하세요.', '{"mustInclude":["균형 트리로 검색·삽입·삭제가 O(log N)","노드에 여러 키를 저장해 디스크 접근 횟수를 줄임","리프 노드끼리 연결해 범위 검색에 유리(B+Tree)"],"shouldInclude":["해시 인덱스와의 비교","이진 트리와의 차이"],"commonMistakes":["B-Tree가 정렬되지 않은 자료구조라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY28XFR6PFRVT3YMWH1G', 'DB', 'ELEMENTARY', 'PRESET', '클러스터형 인덱스와 비클러스터형 인덱스의 차이를 설명하세요.', '{"mustInclude":["클러스터형은 데이터 행 자체가 인덱스 순서로 정렬되어 저장","비클러스터형은 인덱스에 데이터 위치 포인터를 저장","클러스터형은 테이블당 하나"],"shouldInclude":["InnoDB의 기본키와 보조 인덱스","커버링 인덱스"],"commonMistakes":["테이블당 클러스터형 인덱스를 여러 개 만들 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY294D0EKNJNSXDPEN57', 'DB', 'ELEMENTARY', 'PRESET', '인덱스를 걸었는데도 사용되지 않는 경우를 설명하세요.', '{"mustInclude":["인덱스 컬럼에 함수나 연산을 적용","LIKE ''%값'' 같은 앞부분 와일드카드","카디널리티가 낮거나 옵티마이저가 풀 스캔이 유리하다고 판단"],"shouldInclude":["묵시적 형변환","복합 인덱스의 컬럼 순서"],"commonMistakes":["인덱스가 있으면 항상 사용된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2AS21S8KCBV65YVGAJ', 'DB', 'ELEMENTARY', 'PRESET', 'JOIN의 종류와 동작 방식(Nested Loop, Hash, Sort Merge)을 설명하세요.', '{"mustInclude":["Nested Loop는 바깥 테이블 행마다 안쪽을 탐색","Hash Join은 해시 테이블을 만들어 매칭","Sort Merge는 정렬 후 병합"],"shouldInclude":["드라이빙 테이블 선택","인덱스 유무에 따른 성능"],"commonMistakes":["JOIN 방식은 개발자가 항상 직접 고른다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2B3JVS9CDC5DQK8Q7M', 'DB', 'ELEMENTARY', 'PRESET', 'N+1 문제란 무엇이고 어떻게 해결하나요?', '{"mustInclude":["목록 조회 쿼리 1번 후 연관 데이터를 위해 N번의 추가 쿼리가 실행되는 문제","지연 로딩과 반복 접근에서 흔히 발생","fetch join, 배치 사이즈, 조회 쿼리 개선으로 해결"],"shouldInclude":["EntityGraph","페이징과 fetch join의 한계"],"commonMistakes":["N+1이 DB 서버 설정 문제라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2CYT7S608TFWJGN37T', 'DB', 'ELEMENTARY', 'PRESET', '락(Lock)의 종류와 낙관적 락·비관적 락의 차이를 설명하세요.', '{"mustInclude":["비관적 락은 충돌을 가정해 먼저 잠금(SELECT FOR UPDATE)","낙관적 락은 충돌이 드물다고 가정해 버전으로 충돌을 검사","공유 락과 배타 락"],"shouldInclude":["데드락 가능성","재시도 처리"],"commonMistakes":["낙관적 락도 읽는 시점에 SELECT FOR UPDATE처럼 행을 미리 잠근다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2D6EPXHBFBGZNF7X0J', 'DB', 'ELEMENTARY', 'PRESET', '정규화 1NF, 2NF, 3NF를 예시와 함께 설명하세요.', '{"mustInclude":["1NF는 컬럼이 원자값","2NF는 부분 함수 종속 제거","3NF는 이행 함수 종속 제거"],"shouldInclude":["BCNF","반정규화를 하는 경우"],"commonMistakes":["정규화 단계를 올릴수록 반드시 이득이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2E5DMCBHCNE3VTH95S', 'DB', 'ELEMENTARY', 'PRESET', 'VIEW와 서브쿼리, 임시 테이블의 차이는 무엇인가요?', '{"mustInclude":["VIEW는 저장된 쿼리로 가상 테이블처럼 사용","서브쿼리는 쿼리 안에 포함된 쿼리","임시 테이블은 세션 동안 실제 데이터를 저장"],"shouldInclude":["보안과 단순화 목적","구체화된 뷰"],"commonMistakes":["(일반) VIEW가 데이터를 별도로 복사해 저장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2FB84GJ110XRQ50K4K', 'DB', 'ELEMENTARY', 'PRESET', 'DB 커넥션 풀은 무엇이고 왜 사용하나요?', '{"mustInclude":["미리 연결을 만들어 두고 재사용","연결 생성·종료 비용을 줄이고 동시 연결 수를 제한","풀 크기가 부족하면 요청이 대기"],"shouldInclude":["HikariCP","커넥션 누수"],"commonMistakes":["풀 크기를 무조건 크게 하는 것이 좋다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / DB / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2G67RFC1C2KDBNBT93', 'DB', 'INTERMEDIATE', 'PRESET', 'MVCC(다중 버전 동시성 제어)는 어떻게 동작하나요?', '{"mustInclude":["데이터의 여러 버전을 유지해 읽기가 쓰기를 막지 않음","READ COMMITTED는 문장마다 새 스냅샷을 사용하고, PostgreSQL의 REPEATABLE READ는 트랜잭션의 첫 조회 또는 데이터 변경 명령에서 스냅샷을 확정해 트랜잭션이 끝날 때까지 재사용","undo 로그나 버전 체인으로 과거 버전을 조회"],"shouldInclude":["격리 수준에 따른 스냅샷 시점","오래된 버전 정리(vacuum, purge)"],"commonMistakes":["MVCC에서는 쓰기끼리도 충돌이 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2H5B2642J7CZER67SV', 'DB', 'INTERMEDIATE', 'PRESET', '데드락은 왜 발생하고 DB는 어떻게 처리하나요?', '{"mustInclude":["서로가 가진 락을 기다리는 순환 대기","대기 그래프로 탐지하고 한 트랜잭션을 희생자로 롤백","락 획득 순서 통일, 트랜잭션 짧게 유지로 예방"],"shouldInclude":["타임아웃","재시도 로직"],"commonMistakes":["데드락이 발생하면 DB가 멈춘다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2JZVRMW8MAXAVY5W54', 'DB', 'INTERMEDIATE', 'PRESET', '실행 계획(EXPLAIN)을 보고 쿼리를 어떻게 튜닝하나요?', '{"mustInclude":["접근 방식(풀 스캔, 인덱스 스캔)과 예상 행 수 확인","JOIN 순서와 방식 확인","인덱스 추가, 쿼리 재작성, 통계 정보 갱신"],"shouldInclude":["카디널리티와 선택도","실제 실행 시간(EXPLAIN ANALYZE)"],"commonMistakes":["EXPLAIN 결과의 비용 숫자가 실제 시간이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2KNXKSAYBP433DJV3R', 'DB', 'INTERMEDIATE', 'PRESET', '복합 인덱스(다중 컬럼 인덱스)의 컬럼 순서는 어떻게 정하나요?', '{"mustInclude":["일반적으로 선두 컬럼부터 사용해야 효율적으로 인덱스를 탈 수 있음(최좌측 접두사, 일부 DBMS의 skip scan 예외)","동등 조건 컬럼을 앞에, 범위 조건 컬럼을 뒤에","선택도가 높은 컬럼을 앞에 두는 것을 고려"],"shouldInclude":["정렬 순서와 ORDER BY 활용","커버링 인덱스"],"commonMistakes":["복합 인덱스는 컬럼 순서와 상관없이 항상 사용된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2MJ56E51JZF3R3KAVX', 'DB', 'INTERMEDIATE', 'PRESET', 'DB 복제(Replication)와 샤딩(Sharding)의 차이를 설명하세요.', '{"mustInclude":["복제는 같은 데이터를 여러 노드에 복사해 읽기 분산과 가용성 확보","샤딩은 데이터를 나눠 여러 노드에 저장해 쓰기·용량 확장","복제 지연과 샤드 키 설계, 교차 샤드 조회 문제"],"shouldInclude":["마스터-슬레이브","리밸런싱"],"commonMistakes":["샤딩이 가용성을 자동으로 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2NPMVSV2P8M8MXZCZQ', 'DB', 'INTERMEDIATE', 'PRESET', 'CAP 정리와 BASE를 설명하세요.', '{"mustInclude":["분산 시스템은 일관성, 가용성, 분단 내성을 동시에 모두 만족할 수 없음","네트워크 분단 시 일관성과 가용성 중 선택","BASE는 기본 가용성, 소프트 상태, 결과적 일관성"],"shouldInclude":["CP와 AP 시스템 예","ACID와의 비교"],"commonMistakes":["네트워크 분단이 없는 평상시에도 일관성이나 가용성 중 하나를 항상 포기해야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2P7PSDXAMBVKFVJ9JQ', 'DB', 'INTERMEDIATE', 'PRESET', '쓰기 선행 로그(WAL)는 무엇이고 어떤 역할을 하나요?', '{"mustInclude":["데이터 파일 변경 전에 로그를 먼저 디스크에 기록","장애 시 로그로 커밋된 작업을 재실행하고 미완료 작업을 취소","순차 쓰기라 랜덤 쓰기보다 빠름"],"shouldInclude":["체크포인트","지속성(Durability) 보장"],"commonMistakes":["커밋 시점에 모든 데이터 페이지를 즉시 디스크에 쓴다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2QKYWDNASZ2719106W', 'DB', 'INTERMEDIATE', 'PRESET', 'Redis 같은 캐시를 DB 앞에 둘 때 정합성 문제를 어떻게 다루나요?', '{"mustInclude":["Cache-Aside, Write-Through, Write-Back 전략 비교","DB 갱신 후 캐시 삭제나 TTL로 불일치 시간을 제한","캐시 스탬피드와 중복 갱신 방지 고려"],"shouldInclude":["이중 쓰기의 경쟁 상태","캐시 무효화 순서"],"commonMistakes":["캐시와 DB가 항상 즉시 일치한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2RFBW7ZZXW3EBK0EE7', 'DB', 'INTERMEDIATE', 'PRESET', '페이지네이션에서 OFFSET 방식의 문제와 커서 기반 방식을 설명하세요.', '{"mustInclude":["OFFSET은 건너뛸 행을 모두 읽어 뒤 페이지일수록 느림","중간에 데이터가 바뀌면 중복·누락 가능","커서 기반은 마지막 키 이후부터 조회해 일정한 성능"],"shouldInclude":["정렬 키의 유일성 확보","무한 스크롤과의 궁합"],"commonMistakes":["OFFSET이 대용량에서도 항상 빠르다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2SVBY8CHT54EG2N1KF', 'DB', 'INTERMEDIATE', 'PRESET', '대용량 테이블에서 파티셔닝은 언제 쓰고 어떤 이점이 있나요?', '{"mustInclude":["테이블을 범위·해시·리스트로 물리적으로 분할","파티션 프루닝으로 필요한 파티션만 조회","오래된 데이터 삭제와 관리가 쉬움"],"shouldInclude":["샤딩과의 차이","파티션 키 설계"],"commonMistakes":["파티셔닝만 하면 어떤 쿼리든 빨라진다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / DataStructure / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2TW2DX52WTK90T86JM', 'DataStructure', 'BEGINNER', 'PRESET', '배열과 연결 리스트의 차이를 설명하세요.', '{"mustInclude":["배열은 연속된 메모리에 저장되어 인덱스 접근이 O(1)","연결 리스트는 노드가 포인터로 연결되어 삽입·삭제가 유리","배열은 중간 삽입·삭제에 요소 이동이 필요"],"shouldInclude":["크기 고정과 동적 크기","캐시 지역성 차이"],"commonMistakes":["연결 리스트도 인덱스로 O(1) 접근이 가능하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2VFR1HZ85RWVRPBZ62', 'DataStructure', 'BEGINNER', 'PRESET', '스택과 큐의 차이를 설명하세요.', '{"mustInclude":["스택은 후입선출(LIFO)","큐는 선입선출(FIFO)","스택은 push/pop, 큐는 enqueue/dequeue"],"shouldInclude":["함수 호출 스택, 작업 대기열 같은 예","덱(Deque)"],"commonMistakes":["스택과 큐가 모두 선입선출이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2WT4GD4YN91RZX6TVJ', 'DataStructure', 'BEGINNER', 'PRESET', '해시 테이블은 어떻게 동작하나요?', '{"mustInclude":["키를 해시 함수로 인덱스로 변환해 저장","평균 O(1)에 삽입·조회·삭제","해시 충돌이 발생할 수 있음"],"shouldInclude":["체이닝과 개방 주소법","좋은 해시 함수의 조건"],"commonMistakes":["해시 테이블은 항상 O(1)이 보장된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2XW2VVSEXMWR6KK7R5', 'DataStructure', 'BEGINNER', 'PRESET', '시간 복잡도와 Big-O 표기법이란 무엇인가요?', '{"mustInclude":["입력 크기에 따른 연산 횟수의 증가율을 표현","함수의 증가율에 대한 점근적 상한을 나타내는 표기","상수와 낮은 차수는 무시"],"shouldInclude":["O(1), O(log N), O(N), O(N²) 비교","공간 복잡도"],"commonMistakes":["Big-O가 실제 실행 시간(초)을 나타낸다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2YF846VRMYJ5B4BBWG', 'DataStructure', 'BEGINNER', 'PRESET', '트리와 이진 트리를 설명하세요.', '{"mustInclude":["트리는 노드와 간선으로 이루어진 계층적 자료구조","이진 트리는 각 노드가 최대 두 개의 자식을 가짐","루트, 리프, 높이, 깊이 같은 용어"],"shouldInclude":["완전·포화 이진 트리","순회 방법 전위·중위·후위"],"commonMistakes":["트리에 사이클이 있을 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY2ZMXWD30MVNDVHX3D1', 'DataStructure', 'BEGINNER', 'PRESET', '이진 탐색 트리(BST)의 특징을 설명하세요.', '{"mustInclude":["왼쪽 서브트리는 작은 값, 오른쪽은 큰 값","탐색·삽입·삭제 평균 O(log N)","한쪽으로 치우치면 최악 O(N)"],"shouldInclude":["중위 순회하면 정렬된 결과","균형 트리가 필요한 이유"],"commonMistakes":["BST가 항상 O(log N)을 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY30QK5XJM9SG9AVJZRY', 'DataStructure', 'BEGINNER', 'PRESET', '그래프란 무엇이고 어떻게 표현하나요?', '{"mustInclude":["정점과 간선으로 이루어진 자료구조","인접 행렬과 인접 리스트로 표현","방향/무방향, 가중치 그래프"],"shouldInclude":["두 표현 방식의 공간·시간 비교","트리와의 관계"],"commonMistakes":["인접 행렬이 항상 메모리를 적게 쓴다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY31BYHKWG0YJ5HT52BS', 'DataStructure', 'BEGINNER', 'PRESET', '힙(Heap)은 무엇이고 어디에 쓰이나요?', '{"mustInclude":["완전 이진 트리 기반으로 부모가 자식보다 크거나(최대 힙) 작은(최소 힙) 구조","최댓값·최솟값을 O(1)에 확인하고 삽입·삭제는 O(log N)","우선순위 큐 구현에 사용"],"shouldInclude":["배열로 구현","힙 정렬"],"commonMistakes":["힙이 전체를 정렬된 상태로 유지한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY326CC6G3M6Y6GDY5CV', 'DataStructure', 'BEGINNER', 'PRESET', '자료구조에서 배열과 리스트(ArrayList)의 차이를 설명하세요.', '{"mustInclude":["배열은 크기가 고정","ArrayList는 내부 배열을 필요 시 확장하는 동적 배열","확장 시 새 배열로 복사하는 비용 발생"],"shouldInclude":["amortized O(1) 추가","LinkedList와 비교"],"commonMistakes":["ArrayList의 크기가 고정이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY33QKYBX5HYG3JTA30V', 'DataStructure', 'BEGINNER', 'PRESET', '큐와 우선순위 큐의 차이를 설명하세요.', '{"mustInclude":["큐는 들어온 순서대로 꺼냄","우선순위 큐는 우선순위가 높은 원소를 먼저 꺼냄","우선순위 큐는 보통 힙으로 구현"],"shouldInclude":["작업 스케줄링 예","동일 우선순위 처리"],"commonMistakes":["우선순위 큐도 선입선출이라고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / DataStructure / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY34RF40E636CRN8KMDY', 'DataStructure', 'ELEMENTARY', 'PRESET', '해시 충돌을 해결하는 방법(체이닝, 개방 주소법)을 비교하세요.', '{"mustInclude":["체이닝은 같은 버킷에 연결 리스트로 저장","개방 주소법은 다른 빈 버킷을 찾아 저장(선형·이차 탐사, 이중 해싱)","개방 주소법은 군집화와 삭제 처리가 문제"],"shouldInclude":["적재율(load factor)과 리해싱","Java HashMap의 트리화"],"commonMistakes":["충돌이 생기면 데이터가 덮어써진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY35SSXHTNWS8K1REY2N', 'DataStructure', 'ELEMENTARY', 'PRESET', 'AVL 트리와 레드-블랙 트리의 차이를 설명하세요.', '{"mustInclude":["둘 다 자가 균형 이진 탐색 트리","AVL은 균형이 더 엄격해 조회가 빠름","레드-블랙은 회전이 적어 삽입·삭제가 유리"],"shouldInclude":["회전 연산","TreeMap 같은 실제 사용 사례"],"commonMistakes":["AVL과 레드-블랙이 균형을 전혀 유지하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3654J397N1R3VM9THZ', 'DataStructure', 'ELEMENTARY', 'PRESET', 'B-Tree와 이진 탐색 트리는 어떻게 다르고 왜 DB가 B-Tree를 쓰나요?', '{"mustInclude":["B-Tree는 노드가 여러 키와 자식을 가진 다진 트리","높이가 낮아 디스크 접근 횟수를 줄임","블록 단위 I/O에 적합"],"shouldInclude":["B+Tree의 리프 연결","범위 조회 효율"],"commonMistakes":["B-Tree가 이진 트리의 한 종류라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY37FSNH4M36Z7RB5NQJ', 'DataStructure', 'ELEMENTARY', 'PRESET', '트라이(Trie)는 무엇이고 언제 사용하나요?', '{"mustInclude":["문자열을 문자 단위로 나눠 저장하는 트리","접두사 검색이 O(L)(문자열 길이)","자동 완성, 사전 검색에 사용"],"shouldInclude":["메모리 사용량 문제","해시 테이블과의 비교"],"commonMistakes":["트라이가 항상 해시보다 메모리를 적게 쓴다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY38RYDYMX2V53NXYA4S', 'DataStructure', 'ELEMENTARY', 'PRESET', '스택과 큐를 각각 연결 리스트와 배열로 구현할 때의 차이를 설명하세요.', '{"mustInclude":["배열 스택은 top 인덱스로 간단하고 크기 제한이 있음","연결 리스트 구현은 크기 제한이 없고 노드 할당 비용이 있음","큐는 원형 큐로 공간 낭비를 줄임"],"shouldInclude":["동적 배열 확장","head·tail 포인터"],"commonMistakes":["배열 큐에서 앞쪽 요소를 제거해도 빈 공간이 자동으로 재사용된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY391Q576KS5XJQXZZM5', 'DataStructure', 'ELEMENTARY', 'PRESET', '그래프 순회 BFS와 DFS의 차이를 설명하세요.', '{"mustInclude":["BFS는 큐를 사용해 가까운 정점부터 탐색","DFS는 스택(재귀)을 사용해 깊이 우선 탐색","BFS는 가중치 없는 그래프의 최단 경로에 사용"],"shouldInclude":["시간 복잡도 O(V+E)","방문 체크"],"commonMistakes":["DFS가 최단 경로를 항상 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3A01Y6EGPM2WT9QJ3K', 'DataStructure', 'ELEMENTARY', 'PRESET', '우선순위 큐를 힙으로 구현할 때 삽입과 삭제 과정을 설명하세요.', '{"mustInclude":["삽입은 마지막에 넣고 위로 올리며 비교(sift up)","삭제는 루트를 빼고 마지막 원소를 루트로 옮긴 뒤 아래로 내림(sift down)","둘 다 O(log N)"],"shouldInclude":["배열 인덱스로 부모·자식 계산","힙 생성 O(N)"],"commonMistakes":["힙 삽입이 O(1)이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3BADEZSJVN9T94NHSR', 'DataStructure', 'ELEMENTARY', 'PRESET', '유니온 파인드(Disjoint Set)는 무엇이고 어떻게 최적화하나요?', '{"mustInclude":["서로소 집합을 합치고 대표를 찾는 자료구조","경로 압축으로 find를 빠르게","랭크(크기) 기준 합치기로 트리 높이 억제"],"shouldInclude":["크루스칼 알고리즘에서의 활용","거의 O(1)에 가까운 α(N)"],"commonMistakes":["유니온 파인드로 최단 경로를 구한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3CP17HGMW44A58NRS4', 'DataStructure', 'ELEMENTARY', 'PRESET', '정렬된 배열, 연결 리스트, BST, 해시 테이블에서 탐색의 시간 복잡도를 비교하세요.', '{"mustInclude":["정렬 배열은 이진 탐색 O(log N)","연결 리스트는 순차 탐색 O(N)","BST는 평균 O(log N)이고 해시는 평균 O(1)"],"shouldInclude":["각 구조의 최악의 경우","순서가 필요한지에 따른 선택"],"commonMistakes":["해시 테이블로 범위 검색이 효율적이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3DWVHAM7V9F6Y08KAW', 'DataStructure', 'ELEMENTARY', 'PRESET', '순환 큐(원형 큐)는 왜 사용하나요?', '{"mustInclude":["배열 큐에서 앞쪽의 빈 공간이 낭비되는 문제를 해결","front와 rear를 나머지 연산으로 순환","가득 참과 빔을 구분하는 방법 필요"],"shouldInclude":["링 버퍼 사례","고정 크기 버퍼"],"commonMistakes":["원형 큐는 크기를 무한히 늘릴 수 있다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / DataStructure / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3ER43B4B6PD71ZY6BF', 'DataStructure', 'INTERMEDIATE', 'PRESET', '해시 테이블의 리해싱과 동적 확장은 어떻게 동작하나요?', '{"mustInclude":["적재율이 임계값을 넘으면 버킷 수를 늘리고 모든 키를 다시 배치","리해싱은 O(N)이지만 확장이 드물어 평균적으로 O(1)","버킷 크기를 소수나 2의 거듭제곱으로 두는 이유"],"shouldInclude":["incremental rehashing","Java HashMap 구현"],"commonMistakes":["확장해도 기존 키의 위치가 그대로라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3FJ881SRT243XQARHB', 'DataStructure', 'INTERMEDIATE', 'PRESET', 'Skip List는 무엇이고 균형 트리와 비교해 어떤 장단점이 있나요?', '{"mustInclude":["연결 리스트에 여러 레벨의 포인터를 두어 평균 O(log N) 탐색","확률적으로 레벨을 정해 구현이 단순","락 없이도 동시성 구현이 비교적 쉬움(예: ConcurrentSkipListMap)"],"shouldInclude":["메모리 사용량","최악의 경우 보장 여부"],"commonMistakes":["Skip List가 항상 최악 O(log N)을 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3GDXN236RVRERNK38T', 'DataStructure', 'INTERMEDIATE', 'PRESET', '블룸 필터(Bloom Filter)는 무엇이고 어떤 특징이 있나요?', '{"mustInclude":["여러 해시 함수와 비트 배열로 원소의 존재 여부를 확률적으로 확인","거짓 양성은 있지만 거짓 음성은 없음","메모리를 매우 적게 사용"],"shouldInclude":["삭제가 어려움","캐시 조회 전 필터 사례"],"commonMistakes":["블룸 필터가 존재하지 않는 원소를 있다고 하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3H9B87PGAFMN0PH26S', 'DataStructure', 'INTERMEDIATE', 'PRESET', 'LRU 캐시를 어떻게 구현하나요?', '{"mustInclude":["해시 맵과 이중 연결 리스트를 함께 사용","조회 시 해당 노드를 맨 앞으로 이동","용량 초과 시 맨 뒤의 노드를 제거하며 모두 O(1)"],"shouldInclude":["LinkedHashMap 활용","동시성 처리"],"commonMistakes":["해시 맵만으로 O(1) LRU를 구현할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3J5AGTHQAJ6K0ZKSN7', 'DataStructure', 'INTERMEDIATE', 'PRESET', '세그먼트 트리와 펜윅 트리는 어떤 문제에 쓰이나요?', '{"mustInclude":["구간 합·최솟값 같은 구간 질의와 점 갱신을 O(log N)에 처리","세그먼트 트리는 다양한 연산을 지원","펜윅 트리는 구현이 간단하고 메모리가 적음"],"shouldInclude":["지연 전파(Lazy Propagation)","누적 합 배열과의 비교"],"commonMistakes":["누적 합 배열이 갱신에도 O(1)이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3KGHXCMNJ7BJ7B2D5S', 'DataStructure', 'INTERMEDIATE', 'PRESET', '레드-블랙 트리의 삽입 시 회전과 색 변경 규칙을 설명하세요.', '{"mustInclude":["새 노드는 빨간색으로 삽입","부모가 빨간색이면 삼촌의 색에 따라 재색칠 또는 회전","루트는 검은색이고 빨간 노드의 자식은 검은색이며 모든 경로의 검은 노드 수가 같음"],"shouldInclude":["높이가 2log(N+1) 이하","AVL과의 회전 횟수 비교"],"commonMistakes":["레드-블랙 트리가 완전 이진 트리라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3MCDPCZ8FFFJ2YCDA6', 'DataStructure', 'INTERMEDIATE', 'PRESET', 'B+Tree가 DB 인덱스에 적합한 이유는 무엇인가요?', '{"mustInclude":["내부 노드에는 키만 저장해 팬아웃이 커서 높이가 낮음","데이터는 리프에만 있고 리프가 연결 리스트로 이어져 범위 조회가 빠름","블록 단위 I/O에 맞춰 설계"],"shouldInclude":["B-Tree와의 차이","노드 분할과 병합"],"commonMistakes":["B+Tree의 내부 노드에도 실제 데이터가 저장된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3NYN8FHY73F6P808M0', 'DataStructure', 'INTERMEDIATE', 'PRESET', 'LSM Tree와 B-Tree의 차이를 설명하세요.', '{"mustInclude":["LSM은 메모리 테이블에 쓰고 정렬된 파일로 플러시해 순차 쓰기에 강함","컴팩션으로 파일을 병합하며 읽기 증폭과 쓰기 증폭이 생김","B-Tree는 제자리 갱신으로 읽기에 유리"],"shouldInclude":["블룸 필터로 읽기 최적화","Cassandra, RocksDB 사례"],"commonMistakes":["LSM Tree는 쓰기가 느리다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3PAK6KCN7J2Y11TDC7', 'DataStructure', 'INTERMEDIATE', 'PRESET', '힙 정렬, 퀵 정렬, 병합 정렬에 쓰이는 자료구조적 특성을 비교하세요.', '{"mustInclude":["힙 정렬은 힙으로 제자리에서 O(N log N)이지만 불안정","병합 정렬은 안정 정렬이고 추가 공간 O(N)","퀵 정렬은 평균 O(N log N)이고 최악 O(N²)"],"shouldInclude":["캐시 효율","피벗 선택"],"commonMistakes":["힙 정렬이 안정 정렬이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3Q56J7VVGXK2ZR4RNE', 'DataStructure', 'INTERMEDIATE', 'PRESET', '그래프를 인접 행렬과 인접 리스트로 표현할 때의 선택 기준을 설명하세요.', '{"mustInclude":["인접 행렬은 O(V²) 공간이고 간선 존재 확인이 O(1)","인접 리스트는 O(V+E) 공간이며 희소 그래프에 적합","밀집 그래프에서는 행렬이 유리할 수 있음"],"shouldInclude":["이웃 순회 비용","가중치와 방향성 표현"],"commonMistakes":["희소 그래프에도 인접 행렬이 항상 유리하다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / Algorithm / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3RSX54XETFZCPQ2K7T', 'Algorithm', 'BEGINNER', 'PRESET', '버블 정렬, 선택 정렬, 삽입 정렬의 동작 방식과 시간 복잡도를 설명하세요.', '{"mustInclude":["버블 정렬은 인접한 원소를 비교해 교환","선택 정렬은 최솟값을 골라 앞에 배치","삽입 정렬은 정렬된 부분에 원소를 삽입하며 셋 다 평균 O(N²)"],"shouldInclude":["삽입 정렬은 거의 정렬된 입력에서 빠름","안정성 비교"],"commonMistakes":["세 정렬이 모두 O(N log N)이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3SYDVTFVDGMCW2TC78', 'Algorithm', 'BEGINNER', 'PRESET', '이진 탐색은 어떻게 동작하고 전제 조건은 무엇인가요?', '{"mustInclude":["정렬된 배열의 중간값과 비교해 탐색 범위를 절반으로 줄임","시간 복잡도는 O(log N)","데이터가 정렬되어 있어야 함"],"shouldInclude":["경계 조건과 오버플로 주의","lower bound / upper bound"],"commonMistakes":["정렬되지 않은 배열에도 이진 탐색을 쓸 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3TD3XHCE0YRQ8P45MW', 'Algorithm', 'BEGINNER', 'PRESET', '재귀 함수란 무엇이고 사용 시 주의할 점은 무엇인가요?', '{"mustInclude":["함수가 자기 자신을 호출해 문제를 작은 문제로 나눔","종료 조건(기저 조건)이 반드시 필요","호출이 깊어지면 스택 오버플로 가능"],"shouldInclude":["피보나치 같은 예","꼬리 재귀"],"commonMistakes":["재귀는 반복문보다 항상 빠르다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3V7WY8FRRMM1RYC7Q8', 'Algorithm', 'BEGINNER', 'PRESET', '시간 복잡도를 비교할 때 O(N)과 O(N²)의 차이를 설명하세요.', '{"mustInclude":["O(N)은 입력에 비례해 증가","O(N²)은 입력이 두 배가 되면 연산이 약 네 배","입력이 클수록 차이가 커짐"],"shouldInclude":["중첩 반복문 예","상수와 낮은 차수 무시"],"commonMistakes":["작은 입력에서도 O(N²)가 항상 느리다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3W94Z54RFW85QAN58S', 'Algorithm', 'BEGINNER', 'PRESET', 'BFS와 DFS는 무엇이고 어떻게 다른가요?', '{"mustInclude":["BFS는 큐로 가까운 노드부터 탐색","DFS는 스택 또는 재귀로 깊이 우선 탐색","방문 체크로 중복 방문 방지"],"shouldInclude":["미로 탐색과 경로 존재 확인","시간 복잡도 O(V+E)"],"commonMistakes":["BFS는 재귀로만 구현할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3X54P68AA143A5SY8G', 'Algorithm', 'BEGINNER', 'PRESET', '정렬 알고리즘의 안정성(stable)이란 무엇인가요?', '{"mustInclude":["같은 키를 가진 원소의 상대적 순서가 정렬 후에도 유지","병합 정렬과 삽입 정렬은 안정, 퀵 정렬과 힙 정렬은 불안정","여러 기준으로 연속 정렬할 때 중요"],"shouldInclude":["Java의 Arrays.sort 구현","안정 정렬이 필요한 사례"],"commonMistakes":["안정 정렬이면 결과가 항상 더 빠르다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3YC2NYFR15T2WTAG6B', 'Algorithm', 'BEGINNER', 'PRESET', '스택을 이용해 괄호 검사 문제를 어떻게 푸나요?', '{"mustInclude":["여는 괄호는 push","닫는 괄호가 오면 pop해서 짝이 맞는지 확인","끝에 스택이 비어 있어야 올바른 문자열"],"shouldInclude":["종류가 다른 괄호 처리","시간 복잡도 O(N)"],"commonMistakes":["카운터 하나로 모든 괄호 종류를 검사할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY3ZF4HY1NK6Y95GN81Z', 'Algorithm', 'BEGINNER', 'PRESET', '그리디 알고리즘이란 무엇인가요?', '{"mustInclude":["각 단계에서 지금 가장 좋아 보이는 선택을 하는 방식","항상 최적해를 보장하지는 않음","탐욕 선택 속성과 최적 부분 구조가 있을 때 정당"],"shouldInclude":["동전 거스름돈, 활동 선택 문제","반례로 검증"],"commonMistakes":["그리디는 항상 최적해를 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY404ASS7TK9BNRHRC66', 'Algorithm', 'BEGINNER', 'PRESET', '완전 탐색(브루트 포스)과 그 한계를 설명하세요.', '{"mustInclude":["가능한 모든 경우를 검사해 정답을 찾음","구현이 단순하고 항상 정확","입력이 커지면 시간이 급격히 증가"],"shouldInclude":["가지치기로 줄이는 방법","시간 제한과 입력 크기로 판단"],"commonMistakes":["브루트 포스는 정확하지 않을 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY418VSSWS266GJWJ5RH', 'Algorithm', 'BEGINNER', 'PRESET', '투 포인터 기법이란 무엇인가요?', '{"mustInclude":["배열에서 두 개의 인덱스를 움직이며 조건을 만족하는 구간이나 쌍을 찾음","정렬된 배열에서 합이 목표인 쌍 찾기에 활용","중첩 반복문 O(N²)을 O(N)으로 줄임"],"shouldInclude":["슬라이딩 윈도우와의 관계","포인터 이동 규칙"],"commonMistakes":["투 포인터는 정렬 여부와 관계없이 항상 같은 방식으로 쓸 수 있다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / Algorithm / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY42Y5SZVYY6FA8R7RMZ', 'Algorithm', 'ELEMENTARY', 'PRESET', '퀵 정렬의 동작 원리와 시간 복잡도를 설명하세요.', '{"mustInclude":["피벗을 기준으로 작은 값과 큰 값으로 분할","분할된 부분을 재귀적으로 정렬","평균 O(N log N), 최악 O(N²)"],"shouldInclude":["피벗 선택 전략","제자리 정렬이지만 불안정"],"commonMistakes":["퀵 정렬의 최악이 O(N log N)이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY43CMYVQDBYYMMM01JM', 'Algorithm', 'ELEMENTARY', 'PRESET', '병합 정렬의 동작 원리와 특징을 설명하세요.', '{"mustInclude":["배열을 반으로 나누고 각각 정렬한 뒤 병합","항상 O(N log N)","추가 공간 O(N)이 필요하고 안정 정렬"],"shouldInclude":["연결 리스트 정렬에 유리","외부 정렬"],"commonMistakes":["병합 정렬이 추가 메모리 없이 동작한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY44WRQSTT0HZ81S7GEK', 'Algorithm', 'ELEMENTARY', 'PRESET', '다이나믹 프로그래밍(DP)이란 무엇이고 어떤 조건에서 쓰나요?', '{"mustInclude":["큰 문제를 작은 부분 문제로 나누어 결과를 저장하고 재사용","최적 부분 구조와 중복되는 부분 문제 조건","메모이제이션(Top-down)과 타뷸레이션(Bottom-up)"],"shouldInclude":["피보나치, 배낭 문제","분할 정복과의 차이"],"commonMistakes":["DP가 분할 정복과 완전히 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4523FXZR307W0HMRT1', 'Algorithm', 'ELEMENTARY', 'PRESET', '다익스트라 알고리즘은 어떻게 동작하나요?', '{"mustInclude":["시작점에서 각 정점까지의 최단 거리를 우선순위 큐로 확정해 나감","음의 가중치가 없는 그래프에서만 사용","우선순위 큐 사용 시 O((V+E) log V)"],"shouldInclude":["벨만-포드와의 차이","경로 복원"],"commonMistakes":["음수 간선이 있어도 다익스트라가 항상 동작한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY46JM6Q23DCMNR734Y6', 'Algorithm', 'ELEMENTARY', 'PRESET', '최소 신장 트리(MST)를 구하는 크루스칼과 프림 알고리즘을 비교하세요.', '{"mustInclude":["크루스칼은 간선을 가중치순으로 정렬해 사이클이 없으면 추가(유니온 파인드)","프림은 시작 정점에서 가장 가까운 정점을 확장","크루스칼은 희소 그래프, 프림은 밀집 그래프에 유리"],"shouldInclude":["시간 복잡도","MST의 정의"],"commonMistakes":["MST가 두 정점 사이의 최단 경로를 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY47CTM7M9BVD4NYVS5G', 'Algorithm', 'ELEMENTARY', 'PRESET', '분할 정복이란 무엇이고 예시를 들어 설명하세요.', '{"mustInclude":["문제를 작은 부분 문제로 나눠 풀고 결과를 합침","병합 정렬, 퀵 정렬, 이진 탐색이 대표적","부분 문제가 독립적"],"shouldInclude":["마스터 정리로 복잡도 분석","DP와의 차이"],"commonMistakes":["분할 정복은 부분 문제가 중복될 때 쓴다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY480SAPXQWF0QFPMCJX', 'Algorithm', 'ELEMENTARY', 'PRESET', '백트래킹이란 무엇이고 완전 탐색과 어떻게 다른가요?', '{"mustInclude":["해를 단계적으로 구성하다가 조건에 맞지 않으면 되돌아감","가능성이 없는 경로를 가지치기해 탐색량을 줄임","N-Queen, 순열·조합 생성에 사용"],"shouldInclude":["상태 복원","시간 복잡도 감소 정도"],"commonMistakes":["백트래킹은 가지치기 없이 모든 경우를 탐색한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY490EC29V0QZTTVBVBM', 'Algorithm', 'ELEMENTARY', 'PRESET', '위상 정렬은 무엇이고 어떤 그래프에서 가능한가요?', '{"mustInclude":["방향 그래프의 정점을 간선 방향을 거스르지 않게 나열","사이클이 없는 방향 그래프(DAG)에서만 가능","진입 차수가 0인 정점부터 처리(Kahn)하거나 DFS 사용"],"shouldInclude":["작업 선후 관계, 빌드 의존성","사이클 감지"],"commonMistakes":["사이클이 있어도 위상 정렬이 가능하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4AC125C528W4N90J6S', 'Algorithm', 'ELEMENTARY', 'PRESET', 'DP의 메모이제이션과 타뷸레이션의 차이를 설명하세요.', '{"mustInclude":["메모이제이션은 재귀로 필요한 값만 계산해 저장(Top-down)","타뷸레이션은 작은 문제부터 표를 채움(Bottom-up)","재귀는 깊이 제한이 있을 수 있음"],"shouldInclude":["공간 최적화","점화식 설계"],"commonMistakes":["타뷸레이션은 재귀를 사용한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4BGAT7V598BQ9S4X4Z', 'Algorithm', 'ELEMENTARY', 'PRESET', '투 포인터와 슬라이딩 윈도우를 어떤 문제에 사용하나요?', '{"mustInclude":["연속 구간의 합·길이 조건 문제를 O(N)에 해결","윈도우의 시작과 끝을 조건에 따라 이동","중복 계산을 피해 갱신"],"shouldInclude":["부분 배열 합 문제","정렬된 배열에서 쌍 찾기"],"commonMistakes":["슬라이딩 윈도우는 매번 구간 전체를 다시 계산한다고 설명"]}', NOW());

-- ============================================================
-- CS 기초 / Algorithm / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4CQCM2QP8C2KA3G3BZ', 'Algorithm', 'INTERMEDIATE', 'PRESET', '마스터 정리를 이용해 재귀 알고리즘의 시간 복잡도를 어떻게 구하나요?', '{"mustInclude":["T(n)=aT(n/b)+f(n) 꼴의 점화식에 적용","n^(log_b a)와 f(n)을 비교해 세 경우로 판단","병합 정렬은 O(N log N)"],"shouldInclude":["적용할 수 없는 경우","재귀 트리 방법"],"commonMistakes":["모든 재귀식에 마스터 정리를 적용할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4DKV90RYMNJQG7H684', 'Algorithm', 'INTERMEDIATE', 'PRESET', '벨만-포드 알고리즘은 다익스트라와 어떻게 다른가요?', '{"mustInclude":["음의 가중치 간선이 있어도 최단 경로를 구함","간선을 V-1번 완화(relaxation)하고 한 번 더 확인해 음수 사이클 탐지","시간 복잡도 O(VE)로 다익스트라보다 느림"],"shouldInclude":["음수 사이클이 있으면 최단 경로가 정의되지 않음","SPFA"],"commonMistakes":["음수 사이클이 있어도 최단 경로가 구해진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4EAWP8Y1BDS93XJZ83', 'Algorithm', 'INTERMEDIATE', 'PRESET', '플로이드-워셜 알고리즘은 무엇이고 언제 사용하나요?', '{"mustInclude":["모든 정점 쌍 사이의 최단 거리를 구하는 DP","거쳐 가는 정점 k를 하나씩 늘리며 갱신","시간 복잡도 O(V³)로 정점 수가 작을 때 사용"],"shouldInclude":["음수 간선 허용","경로 복원"],"commonMistakes":["단일 출발점 최단 경로 전용 알고리즘이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4F0MR3C87P8BYRTRC7', 'Algorithm', 'INTERMEDIATE', 'PRESET', 'KMP 알고리즘은 어떤 문제를 해결하고 핵심 아이디어는 무엇인가요?', '{"mustInclude":["문자열 검색을 O(N+M)에 수행","실패 함수(접두사=접미사 길이)로 불일치 시 되돌아가는 위치를 계산","텍스트 포인터를 되돌리지 않음"],"shouldInclude":["브루트 포스 O(NM)와의 비교","라빈-카프"],"commonMistakes":["KMP가 패턴 전처리 없이 동작한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4G1JG5R9MZH5ZB5MBY', 'Algorithm', 'INTERMEDIATE', 'PRESET', '배낭 문제(0/1 knapsack)를 DP로 푸는 방법을 설명하세요.', '{"mustInclude":["dp[i][w]를 i번째 물건까지 고려했을 때 무게 w의 최대 가치로 정의","물건을 넣는 경우와 넣지 않는 경우 중 큰 값 선택","시간 O(NW), 공간은 1차원으로 최적화"],"shouldInclude":["의사 다항 시간","분할 가능한 배낭(그리디)과의 차이"],"commonMistakes":["0/1 배낭도 가치 대비 무게 그리디로 항상 풀린다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4HASEBQE4HGZDJ26GG', 'Algorithm', 'INTERMEDIATE', 'PRESET', '최장 증가 부분 수열(LIS)을 O(N log N)에 구하는 방법을 설명하세요.', '{"mustInclude":["길이별로 끝 값이 가장 작은 수열의 마지막 값을 배열로 유지","새 값을 이진 탐색으로 위치를 찾아 교체하거나 뒤에 추가","배열의 길이가 LIS의 길이"],"shouldInclude":["O(N²) DP와의 비교","실제 수열 복원"],"commonMistakes":["유지하는 배열이 실제 LIS 자체라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4J43WMPK57W6CGMVA4', 'Algorithm', 'INTERMEDIATE', 'PRESET', 'NP, NP-완전, NP-난해의 차이를 설명하세요.', '{"mustInclude":["NP는 해가 주어지면 다항 시간에 검증 가능한 문제","NP-완전은 NP이면서 모든 NP 문제가 다항 시간에 환원되는 문제","NP-난해는 NP-완전 이상으로 어려운 문제로 NP에 속하지 않을 수 있음"],"shouldInclude":["P=NP 문제","근사 알고리즘과 휴리스틱"],"commonMistakes":["NP가 ''다항 시간에 풀 수 없는 문제''라는 뜻이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4K75HPWPMEQESWQ5XP', 'Algorithm', 'INTERMEDIATE', 'PRESET', 'amortized(분할 상환) 분석이란 무엇인가요?', '{"mustInclude":["연산 시퀀스 전체의 총비용을 연산 수로 나눈 평균 비용","가끔 비싼 연산이 있어도 평균은 낮을 수 있음","동적 배열의 확장 비용이 대표 예"],"shouldInclude":["평균 케이스 분석과의 차이","집계·회계 방법"],"commonMistakes":["amortized가 확률적 평균과 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4MEKPDSVD54HAZSFC7', 'Algorithm', 'INTERMEDIATE', 'PRESET', '강한 연결 요소(SCC)를 구하는 방법을 설명하세요.', '{"mustInclude":["방향 그래프에서 서로 도달 가능한 정점들의 최대 집합","코사라주나 타잔 알고리즘이 DFS를 이용해 O(V+E)","SCC를 하나로 묶으면 DAG가 됨"],"shouldInclude":["위상 정렬과의 관계","2-SAT 응용"],"commonMistakes":["무방향 그래프의 연결 요소와 항상 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4NTNNH06BQSM9C2AQX', 'Algorithm', 'INTERMEDIATE', 'PRESET', 'LCA(최소 공통 조상)를 구하는 방법을 설명하세요.', '{"mustInclude":["두 노드의 깊이를 맞춘 뒤 함께 올라가며 처음 만나는 노드 탐색","희소 테이블(binary lifting)로 2^k번째 조상을 저장해 O(log N)","전처리 O(N log N)"],"shouldInclude":["오일러 투어와 RMQ","트리 위 경로 쿼리"],"commonMistakes":["LCA가 두 노드의 부모라고 설명"]}', NOW());

-- ============================================================
-- 언어 / Java / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4P8QT45MW72MB17WEY', 'Java', 'BEGINNER', 'PRESET', 'JDK, JRE, JVM의 차이를 설명하세요.', '{"mustInclude":["JVM은 바이트코드를 실행하는 가상 머신","JRE는 JVM과 실행에 필요한 라이브러리","JDK는 JRE에 컴파일러 등 개발 도구를 포함"],"shouldInclude":["플랫폼 독립성","javac와 java 명령"],"commonMistakes":["JVM이 소스 코드를 직접 실행한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4QVP588DMZBJPY1JQ0', 'Java', 'BEGINNER', 'PRESET', '자바는 어떻게 플랫폼에 독립적으로 동작하나요?', '{"mustInclude":["소스를 바이트코드로 컴파일","JVM이 운영체제에 맞게 바이트코드를 실행","Write Once, Run Anywhere"],"shouldInclude":["JIT 컴파일러","JVM 자체는 플랫폼에 종속"],"commonMistakes":["자바 프로그램이 기계어로 한 번 컴파일되어 어디서나 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4R449HCVT07X30AFBC', 'Java', 'BEGINNER', 'PRESET', '기본형(primitive)과 참조형(reference) 타입의 차이는 무엇인가요?', '{"mustInclude":["기본형은 값 자체를 저장","참조형은 객체의 주소(참조)를 저장","기본형은 null을 가질 수 없음"],"shouldInclude":["박싱과 언박싱","지역 변수의 값·참조는 스택, 객체(와 그 필드)는 힙에 저장된다는 점"],"commonMistakes":["String이 기본형이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4SK2Y1M9530J70XAPP', 'Java', 'BEGINNER', 'PRESET', '객체지향의 4대 특징(캡슐화, 상속, 다형성, 추상화)을 설명하세요.', '{"mustInclude":["캡슐화는 데이터와 동작을 묶고 접근을 제한","상속은 부모의 속성과 기능을 재사용","다형성은 같은 인터페이스로 다양한 구현을 사용","추상화는 불필요한 세부 사항을 숨기고 핵심 개념과 공통 특징만 드러냄"],"shouldInclude":["접근 제어자","캡슐화와 추상화의 차이"],"commonMistakes":["상속만이 코드 재사용 방법이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4TTPZ0P57C3ZHVB1PD', 'Java', 'BEGINNER', 'PRESET', '오버로딩과 오버라이딩의 차이를 설명하세요.', '{"mustInclude":["오버로딩은 같은 이름에 매개변수가 다른 메서드를 정의(컴파일 타임)","오버라이딩은 상위 클래스의 메서드를 하위 클래스에서 재정의(런타임)","오버라이딩은 시그니처가 같아야 함"],"shouldInclude":["반환 타입 규칙","@Override"],"commonMistakes":["오버로딩이 상속 관계에서만 가능하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4V96E3YDXVTJGS3HG5', 'Java', 'BEGINNER', 'PRESET', '인터페이스와 추상 클래스의 차이를 설명하세요.', '{"mustInclude":["인터페이스는 구현할 규약을 정의하며 다중 구현 가능","추상 클래스는 공통 상태와 일부 구현을 가질 수 있고 단일 상속","추상 클래스는 생성자와 필드를 가질 수 있음"],"shouldInclude":["default 메서드","언제 어느 것을 쓰는가"],"commonMistakes":["클래스는 여러 개의 추상 클래스를 상속할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4WGDN6T5TJFVHP7DCG', 'Java', 'BEGINNER', 'PRESET', 'String, StringBuilder, StringBuffer의 차이는 무엇인가요?', '{"mustInclude":["String은 불변","StringBuilder는 가변이며 동기화하지 않아 빠름","StringBuffer는 가변이며 스레드 안전"],"shouldInclude":["문자열 연결 시 성능","String Pool"],"commonMistakes":["String 객체의 내용을 직접 수정할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4XCH7JBD7DTCRFK1RD', 'Java', 'BEGINNER', 'PRESET', '==와 equals()의 차이를 설명하세요.', '{"mustInclude":["==는 참조(주소) 비교, 기본형은 값 비교","equals()는 객체의 논리적 동등성 비교","String은 equals()를 재정의해 내용을 비교"],"shouldInclude":["equals와 hashCode 함께 재정의","String Pool과 리터럴 비교"],"commonMistakes":["==로 문자열 내용을 비교해야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4YSDN65258YJ3RQF26', 'Java', 'BEGINNER', 'PRESET', '접근 제어자(public, protected, default, private)를 설명하세요.', '{"mustInclude":["public은 어디서나 접근","protected는 같은 패키지와 하위 클래스","default는 같은 패키지, private은 같은 클래스 안"],"shouldInclude":["캡슐화와의 관계","getter/setter"],"commonMistakes":["private 필드도 외부에서 직접 접근할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY4ZP6JF26KGYBDSHC1F', 'Java', 'BEGINNER', 'PRESET', '예외(Exception)의 종류와 try-catch-finally를 설명하세요.', '{"mustInclude":["Checked 예외는 컴파일러가 처리를 강제","Unchecked(런타임) 예외는 강제하지 않음","finally는 예외 여부와 관계없이 실행"],"shouldInclude":["try-with-resources","throw와 throws"],"commonMistakes":["모든 예외를 반드시 catch해야 컴파일된다고 설명"]}', NOW());

-- ============================================================
-- 언어 / Java / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY505N8KQ1WSMVK631QE', 'Java', 'ELEMENTARY', 'PRESET', '자바의 가비지 컬렉션(GC)은 어떻게 동작하나요?', '{"mustInclude":["참조되지 않는 객체를 자동으로 회수","Young 영역과 Old 영역으로 나눠 세대별 수집","Minor GC와 Major(Full) GC"],"shouldInclude":["Stop-the-world","도달 가능성(Reachability)"],"commonMistakes":["GC가 개발자가 호출한 즉시 객체를 해제한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY51055F83Z68GYFM9T0', 'Java', 'ELEMENTARY', 'PRESET', '자바의 컬렉션 프레임워크(List, Set, Map)를 설명하세요.', '{"mustInclude":["List는 순서가 있고 중복 허용","Set은 중복을 허용하지 않음","Map은 키-값 쌍이며 키는 중복 불가"],"shouldInclude":["ArrayList, LinkedList, HashSet, TreeMap 비교","Iterable과 Collection 계층"],"commonMistakes":["Map이 Collection 인터페이스를 상속한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY521XHDXZ7YCNB75FJW', 'Java', 'ELEMENTARY', 'PRESET', 'HashMap의 동작 원리를 설명하세요.', '{"mustInclude":["키의 hashCode로 버킷 위치를 결정","충돌 시 연결 리스트(길어지면 트리)로 저장","equals로 같은 키인지 확인"],"shouldInclude":["load factor와 리사이징","null 키 허용"],"commonMistakes":["HashMap이 키의 순서를 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY53PAR6RQYP3GCJDDV5', 'Java', 'ELEMENTARY', 'PRESET', 'equals()와 hashCode()를 함께 재정의해야 하는 이유는 무엇인가요?', '{"mustInclude":["equals가 같으면 hashCode도 같아야 한다는 규약","어기면 HashMap·HashSet에서 같은 객체를 찾지 못함","동등성 판단에 쓰는 필드를 같이 사용"],"shouldInclude":["불변 객체 키 사용","Objects.hash"],"commonMistakes":["hashCode만 재정의해도 충분하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY54GEAVSNYTQGN9TJRQ', 'Java', 'ELEMENTARY', 'PRESET', '제네릭(Generics)은 왜 사용하고 어떻게 동작하나요?', '{"mustInclude":["컴파일 타임에 타입 안정성을 보장","형변환 코드를 줄임","런타임에는 타입 소거로 타입 정보가 사라짐"],"shouldInclude":["와일드카드","제네릭 배열 생성 불가 이유"],"commonMistakes":["제네릭 타입 정보가 런타임에도 그대로 남는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY55SXWN1ZVZJGNJH7N1', 'Java', 'ELEMENTARY', 'PRESET', '자바의 final 키워드의 의미를 설명하세요.', '{"mustInclude":["변수는 한 번만 할당 가능(재할당 불가)","메서드는 오버라이딩 불가","클래스는 상속 불가"],"shouldInclude":["참조형 final은 참조만 고정되고 객체 내용은 변경 가능","불변 객체와의 관계"],"commonMistakes":["final 참조 변수가 가리키는 객체의 내용도 바꿀 수 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5673786VE8XPW30GSH', 'Java', 'ELEMENTARY', 'PRESET', '자바의 스레드를 만드는 방법과 synchronized의 역할을 설명하세요.', '{"mustInclude":["Thread를 상속하거나 Runnable을 구현","synchronized는 임계 구역에 한 스레드만 진입하게 함","객체의 모니터 락 사용"],"shouldInclude":["ExecutorService","wait/notify"],"commonMistakes":["synchronized가 성능에 영향이 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY57YKQE01ASYXBJ3SJF', 'Java', 'ELEMENTARY', 'PRESET', '자바 8의 람다식과 스트림(Stream)을 설명하세요.', '{"mustInclude":["람다식은 익명 함수를 간결하게 표현","스트림은 컬렉션 데이터를 선언적으로 처리","중간 연산은 지연 실행되고 최종 연산에서 실행"],"shouldInclude":["함수형 인터페이스","스트림은 원본을 변경하지 않음"],"commonMistakes":["스트림이 컬렉션처럼 데이터를 저장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY58BYQFXEZABPMJTQEV', 'Java', 'ELEMENTARY', 'PRESET', 'Optional은 무엇이고 어떻게 사용하나요?', '{"mustInclude":["null일 수 있는 값을 감싸는 컨테이너","NullPointerException을 줄이고 값 부재를 명시","map, orElse, orElseThrow 같은 메서드 제공"],"shouldInclude":["필드·파라미터에는 권장하지 않음","isPresent 남용 지양"],"commonMistakes":["Optional로 감싸면 NPE가 절대 발생하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY59B10AJ9RVWVBAT7MV', 'Java', 'ELEMENTARY', 'PRESET', 'Checked 예외와 Unchecked 예외를 언제 각각 사용하나요?', '{"mustInclude":["Checked는 호출자가 복구할 수 있는 상황에서 처리 강제","Unchecked는 프로그래밍 오류나 복구 불가능한 상황","Spring은 트랜잭션 롤백에서 Unchecked를 기본으로 처리"],"shouldInclude":["예외 변환","빈 catch 블록 지양"],"commonMistakes":["Unchecked 예외는 잡을 수 없다고 설명"]}', NOW());

-- ============================================================
-- 언어 / Java / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5AS3PZPETWDHKQ5WFC', 'Java', 'INTERMEDIATE', 'PRESET', 'JVM의 메모리 구조(Heap, Stack, Metaspace 등)를 설명하세요.', '{"mustInclude":["Heap은 객체가 저장되고 GC 대상","스레드별 Stack은 메서드 호출 프레임과 지역 변수","Metaspace는 클래스 메타데이터(Java 8 이후 PermGen 대체)"],"shouldInclude":["PC 레지스터와 네이티브 메서드 스택","OutOfMemoryError 종류"],"commonMistakes":["Heap이 스레드마다 별도로 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5BCFV0SF5JG395RMCT', 'Java', 'INTERMEDIATE', 'PRESET', 'GC 알고리즘(Serial, Parallel, G1, ZGC)의 차이를 설명하세요.', '{"mustInclude":["Serial은 단일 스레드 수집이며 소규모에 적합","Parallel은 처리량 중심의 다중 스레드 수집","G1은 Region 기반으로 정지 시간을 예측하며 ZGC는 매우 짧은 정지 시간을 목표"],"shouldInclude":["Mark-Sweep-Compact","대용량 힙에서의 선택"],"commonMistakes":["모든 GC가 같은 방식으로 정지 시간이 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5C1JQCS4GE8E6JPZWQ', 'Java', 'INTERMEDIATE', 'PRESET', '자바 메모리 모델(JMM)과 volatile, happens-before를 설명하세요.', '{"mustInclude":["스레드가 변수 값을 캐시해 가시성 문제가 발생할 수 있음","volatile은 가시성과 재정렬 방지를 보장","happens-before는 한 연산의 결과가 다른 연산에 보이는 순서 관계"],"shouldInclude":["volatile은 원자성을 보장하지 않음","synchronized와의 비교"],"commonMistakes":["volatile이 i++의 원자성도 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5DAEG67D07VSTRD5PR', 'Java', 'INTERMEDIATE', 'PRESET', 'synchronized와 ReentrantLock의 차이를 설명하세요.', '{"mustInclude":["synchronized는 블록 진입·종료로 락을 자동 관리","ReentrantLock은 tryLock, 공정성, 인터럽트 가능한 대기를 지원","ReentrantLock은 finally에서 직접 unlock 필요"],"shouldInclude":["Condition","재진입 가능"],"commonMistakes":["ReentrantLock은 자동으로 unlock된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5E8GV3PPAWHR57JS91', 'Java', 'INTERMEDIATE', 'PRESET', 'ConcurrentHashMap은 HashMap과 어떻게 다르고 어떻게 스레드 안전성을 보장하나요?', '{"mustInclude":["HashMap은 스레드 안전하지 않음","ConcurrentHashMap은 버킷 단위 락과 CAS로 동시성 처리","Hashtable보다 동시성이 높음"],"shouldInclude":["null 키·값 불허","복합 연산의 원자성(compute)"],"commonMistakes":["ConcurrentHashMap의 모든 복합 연산이 자동으로 원자적이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5FF60C66FZG2M7H8C7', 'Java', 'INTERMEDIATE', 'PRESET', 'CAS(Compare-And-Swap)와 Atomic 클래스를 설명하세요.', '{"mustInclude":["현재 값이 기대값일 때만 새 값으로 바꾸는 원자적 연산","락 없이 낙관적으로 갱신","충돌 시 재시도하고 ABA 문제가 있을 수 있음"],"shouldInclude":["AtomicInteger","스핀과 CPU 소모"],"commonMistakes":["CAS는 항상 한 번에 성공한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5GACDAZPYY1FZTXG0X', 'Java', 'INTERMEDIATE', 'PRESET', '스레드 풀(ExecutorService)의 동작 방식과 설정 시 주의점을 설명하세요.', '{"mustInclude":["코어 스레드 수, 최대 스레드 수, 작업 큐로 구성","큐가 가득 차면 스레드를 늘리고 한계를 넘으면 거부 정책 적용","작업 특성(CPU·I/O)에 따라 크기 결정"],"shouldInclude":["무한 큐의 위험","종료(shutdown)"],"commonMistakes":["스레드 풀 크기는 클수록 항상 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5H7PEXJX82DFBX9N5G', 'Java', 'INTERMEDIATE', 'PRESET', '리플렉션과 어노테이션 처리는 어떻게 동작하나요?', '{"mustInclude":["런타임에 클래스·메서드·필드 정보를 조회하고 조작","어노테이션은 메타데이터로 리플렉션으로 읽음","성능 비용과 캡슐화 침해 단점"],"shouldInclude":["Spring DI와의 관계","컴파일 타임 어노테이션 프로세서"],"commonMistakes":["리플렉션이 일반 호출과 성능이 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5J60B64Z5QJD3BFN6Q', 'Java', 'INTERMEDIATE', 'PRESET', '클래스 로더와 클래스 로딩 과정을 설명하세요.', '{"mustInclude":["로딩, 링킹(검증·준비·해석), 초기화 단계","부트스트랩, 플랫폼, 애플리케이션 클래스 로더의 계층","부모 위임 모델로 클래스 중복 로드 방지"],"shouldInclude":["커스텀 클래스 로더","클래스 초기화 시점"],"commonMistakes":["모든 클래스가 프로그램 시작 시 한꺼번에 로드된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5K335DRJA82P2AMVSR', 'Java', 'INTERMEDIATE', 'PRESET', '자바에서 불변 객체를 만드는 방법과 장점을 설명하세요.', '{"mustInclude":["필드를 final로 선언하고 setter를 제공하지 않음","가변 객체는 방어적 복사","스레드 안전하고 해시 키로 안전"],"shouldInclude":["record","클래스를 final로 선언"],"commonMistakes":["필드가 final이면 참조 객체 내용도 불변이 된다고 설명"]}', NOW());

-- ============================================================
-- 언어 / Python / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5MCN4W839BZ7466B8P', 'Python', 'BEGINNER', 'PRESET', '파이썬의 리스트와 튜플의 차이를 설명하세요.', '{"mustInclude":["리스트는 변경 가능(mutable)","튜플은 변경 불가능(immutable)","튜플은 딕셔너리 키나 집합 원소로 쓸 수 있음(해시 가능한 경우)"],"shouldInclude":["메모리와 속도 차이","튜플 언패킹"],"commonMistakes":["튜플도 요소를 추가·삭제할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5N9MGMH51HGJVEZ0H2', 'Python', 'BEGINNER', 'PRESET', '딕셔너리와 집합(set)의 특징을 설명하세요.', '{"mustInclude":["딕셔너리는 키-값 쌍을 저장하고 키로 빠르게 조회","집합은 중복 없는 원소의 모음","둘 다 해시 기반이라 평균 O(1) 조회"],"shouldInclude":["키는 해시 가능해야 함","집합 연산(합집합, 교집합)"],"commonMistakes":["집합이 원소의 순서를 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5PHJNRSR7TE6BZ5N3J', 'Python', 'BEGINNER', 'PRESET', '파이썬은 인터프리터 언어라는 말의 의미를 설명하세요.', '{"mustInclude":["소스 코드를 실행 환경(인터프리터)이 읽어 곧바로 실행","별도의 컴파일 명령 없이 바로 실행해 개발이 빠름","CPython은 바이트코드로 컴파일한 뒤 가상 머신이 실행"],"shouldInclude":[".pyc 파일","정적 컴파일 언어와의 속도 차이"],"commonMistakes":["파이썬은 컴파일 과정이 전혀 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5QDST2598QRVP5YG5Q', 'Python', 'BEGINNER', 'PRESET', '파이썬의 동적 타이핑이란 무엇인가요?', '{"mustInclude":["변수에 타입을 선언하지 않고 값이 타입을 가짐","같은 변수에 다른 타입의 값을 대입 가능","타입 오류는 실행 중에 발견"],"shouldInclude":["타입 힌트","강타입 언어라는 점"],"commonMistakes":["파이썬은 타입이 없는 언어라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5RHSRA9QQ5RQJE3QMH', 'Python', 'BEGINNER', 'PRESET', '파이썬의 함수에서 기본 인자와 가변 인자(*args, **kwargs)를 설명하세요.', '{"mustInclude":["기본 인자는 값을 생략하면 기본값 사용","*args는 위치 인자를 튜플로 받음","**kwargs는 키워드 인자를 딕셔너리로 받음"],"shouldInclude":["가변 객체를 기본값으로 쓰면 안 되는 이유","인자 언패킹"],"commonMistakes":["기본 인자의 리스트가 호출마다 새로 만들어진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5S2JT8FEPN46N6QT0N', 'Python', 'BEGINNER', 'PRESET', '리스트 컴프리헨션이란 무엇이고 왜 사용하나요?', '{"mustInclude":["반복문으로 리스트를 만드는 간결한 문법","일반 반복문보다 짧고 대체로 빠름","조건문을 함께 쓸 수 있음"],"shouldInclude":["딕셔너리·집합 컴프리헨션","너무 복잡하면 가독성이 떨어짐"],"commonMistakes":["컴프리헨션이 원본 리스트를 직접 수정한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5TEZPDGB0SSCW6F27P', 'Python', 'BEGINNER', 'PRESET', '파이썬에서 변경 가능(mutable)과 불변(immutable) 객체의 차이를 설명하세요.', '{"mustInclude":["불변은 생성 후 값을 바꿀 수 없음(int, str, tuple)","가변은 같은 객체 안에서 값을 바꿀 수 있음(list, dict, set)","변수는 객체를 가리키는 참조"],"shouldInclude":["함수 인자로 전달할 때의 차이","id()로 확인"],"commonMistakes":["문자열의 일부를 인덱스로 직접 수정할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5VJSQ671PY4D8EPJVP', 'Python', 'BEGINNER', 'PRESET', '예외 처리(try, except, else, finally)를 설명하세요.', '{"mustInclude":["try에서 예외가 발생하면 except가 처리","예외가 없을 때 else 실행","finally는 항상 실행"],"shouldInclude":["특정 예외만 잡는 것의 중요성","raise로 예외 발생"],"commonMistakes":["except만 쓰면 모든 예외를 항상 처리하는 것이 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5WGQDNSEBESPGCT3ED', 'Python', 'BEGINNER', 'PRESET', '모듈과 패키지, import를 설명하세요.', '{"mustInclude":["모듈은 하나의 .py 파일","패키지는 모듈을 모은 디렉터리","import로 다른 모듈의 기능을 가져옴"],"shouldInclude":["__init__.py","if __name__ == ''__main__''"],"commonMistakes":["import하면 매번 모듈이 다시 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5XCMMVDH77887JY2W1', 'Python', 'BEGINNER', 'PRESET', 'with 문과 컨텍스트 매니저는 왜 사용하나요?', '{"mustInclude":["자원을 사용한 뒤 자동으로 정리(파일 닫기 등)","예외가 발생해도 정리 코드 실행","__enter__와 __exit__로 동작"],"shouldInclude":["파일 입출력 예","contextlib"],"commonMistakes":["with 문은 파일에만 쓸 수 있다고 설명"]}', NOW());

-- ============================================================
-- 언어 / Python / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5YPP6ZFW33YZKNJYQY', 'Python', 'ELEMENTARY', 'PRESET', '파이썬의 이터레이터와 제너레이터를 설명하세요.', '{"mustInclude":["이터레이터는 __iter__와 __next__를 가진 객체","제너레이터는 yield로 값을 하나씩 생성하는 함수","값을 필요할 때 만들어 메모리를 절약(지연 평가)"],"shouldInclude":["StopIteration","제너레이터 표현식"],"commonMistakes":["제너레이터가 모든 값을 미리 리스트로 만든다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY5Z7QC2D7WBSNM33NW9', 'Python', 'ELEMENTARY', 'PRESET', '데코레이터는 무엇이고 어떻게 동작하나요?', '{"mustInclude":["함수를 받아 기능을 추가한 새 함수를 반환하는 함수","@ 문법은 함수를 데코레이터로 감싸는 축약","로깅, 인증, 캐싱에 사용"],"shouldInclude":["functools.wraps","인자를 받는 데코레이터"],"commonMistakes":["데코레이터가 원본 함수를 직접 수정한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY60KWKBN9CZHT0N60AK', 'Python', 'ELEMENTARY', 'PRESET', '얕은 복사와 깊은 복사의 차이를 설명하세요.', '{"mustInclude":["얕은 복사는 최상위 객체만 새로 만들고 내부 객체는 공유","깊은 복사는 내부 객체까지 재귀적으로 복사","copy.copy와 copy.deepcopy"],"shouldInclude":["중첩 리스트 예시","슬라이싱 복사는 얕은 복사"],"commonMistakes":["얕은 복사도 중첩된 객체를 독립적으로 복사한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY61QWC21Z7NK3J0DHV9', 'Python', 'ELEMENTARY', 'PRESET', 'GIL(Global Interpreter Lock)이란 무엇인가요?', '{"mustInclude":["CPython에서 한 번에 하나의 스레드만 바이트코드를 실행하게 하는 락","CPU 바운드 작업은 멀티스레드로 속도 향상이 어려움","I/O 바운드 작업은 스레드가 도움됨"],"shouldInclude":["멀티프로세싱으로 우회","참조 카운팅의 스레드 안전성 목적"],"commonMistakes":["GIL 때문에 파이썬은 스레드를 전혀 쓸 수 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY62D0VKD4ENWJXVBKY8', 'Python', 'ELEMENTARY', 'PRESET', '파이썬의 메모리 관리(참조 카운팅과 가비지 컬렉션)를 설명하세요.', '{"mustInclude":["객체마다 참조 횟수를 세어 0이 되면 해제","순환 참조는 별도의 세대별 가비지 컬렉터가 처리","gc 모듈"],"shouldInclude":["약한 참조(weakref)","__del__ 사용 주의"],"commonMistakes":["참조 카운팅만으로 순환 참조도 해제된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY63Q3R8DB9SEPMDVZ65', 'Python', 'ELEMENTARY', 'PRESET', '클래스의 인스턴스 메서드, 클래스 메서드, 정적 메서드를 비교하세요.', '{"mustInclude":["인스턴스 메서드는 첫 인자로 self를 받음","클래스 메서드는 @classmethod로 cls를 받음","정적 메서드는 @staticmethod로 self·cls 없이 동작"],"shouldInclude":["대안 생성자 패턴","상속 시 cls의 역할"],"commonMistakes":["정적 메서드가 인스턴스 상태에 접근할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY646ZKY7ASCW20P4PZH', 'Python', 'ELEMENTARY', 'PRESET', 'is와 ==의 차이를 설명하세요.', '{"mustInclude":["==는 값이 같은지 비교","is는 같은 객체(동일성)인지 비교","None 비교에는 is를 사용"],"shouldInclude":["작은 정수 캐싱","문자열 인터닝"],"commonMistakes":["is로 문자열 값 비교를 해야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY65G2Y81RXH4WDQMQXY', 'Python', 'ELEMENTARY', 'PRESET', '파이썬의 타입 힌트와 mypy 같은 정적 분석 도구를 설명하세요.', '{"mustInclude":["타입 힌트는 런타임에 강제되지 않는 주석 형태의 타입 정보","정적 분석 도구가 타입 오류를 사전에 발견","코드 가독성과 IDE 지원 향상"],"shouldInclude":["Optional, Union","제네릭"],"commonMistakes":["타입 힌트를 쓰면 런타임에 타입 오류가 자동으로 막힌다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY663TQYPGG780JQQCAJ', 'Python', 'ELEMENTARY', 'PRESET', 'lambda와 map, filter, reduce를 설명하세요.', '{"mustInclude":["lambda는 이름 없는 간단한 함수","map은 각 원소에 함수를 적용","filter는 조건을 만족하는 원소만 선택하고 reduce는 값을 누적"],"shouldInclude":["컴프리헨션과의 비교","functools.reduce"],"commonMistakes":["lambda 안에서 여러 줄의 문장을 쓸 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6764P5X1EJC5ZTMRRR', 'Python', 'ELEMENTARY', 'PRESET', '가상 환경(venv)과 pip, requirements.txt를 왜 사용하나요?', '{"mustInclude":["프로젝트별로 독립된 패키지 환경 구성","의존성 버전 충돌 방지","requirements.txt로 같은 환경 재현"],"shouldInclude":["pip freeze","poetry 같은 도구"],"commonMistakes":["모든 프로젝트가 전역 환경을 공유하는 것이 좋다고 설명"]}', NOW());

-- ============================================================
-- 언어 / Python / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY68KYYHE33D7FWJTMHE', 'Python', 'INTERMEDIATE', 'PRESET', 'GIL이 있는 환경에서 동시성을 위해 threading, multiprocessing, asyncio를 어떻게 선택하나요?', '{"mustInclude":["I/O 바운드는 threading이나 asyncio","CPU 바운드는 multiprocessing으로 GIL 우회","asyncio는 단일 스레드 이벤트 루프로 협력적 멀티태스킹"],"shouldInclude":["프로세스 간 통신 비용","concurrent.futures"],"commonMistakes":["asyncio가 CPU 바운드 작업도 병렬로 처리한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY69GR3GXXBCRJ9WPP3H', 'Python', 'INTERMEDIATE', 'PRESET', 'asyncio의 이벤트 루프와 async/await는 어떻게 동작하나요?', '{"mustInclude":["이벤트 루프가 코루틴을 스케줄링","await가 실제로 대기해야 할 때(I/O 등으로 코루틴이 일시 중단될 때) 제어권을 이벤트 루프에 양보해 다른 코루틴 실행(즉시 완료되는 await는 양보하지 않을 수 있음)","블로킹 호출을 쓰면 루프 전체가 멈춤"],"shouldInclude":["asyncio.gather","run_in_executor"],"commonMistakes":["async 함수 안에서 time.sleep을 써도 다른 작업이 진행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6AV8E50FQP282Q63MP', 'Python', 'INTERMEDIATE', 'PRESET', '메타클래스와 디스크립터를 설명하세요.', '{"mustInclude":["메타클래스는 클래스를 만드는 클래스(type)","디스크립터는 __get__, __set__ 등으로 속성 접근을 가로채는 객체","property와 메서드가 디스크립터로 동작"],"shouldInclude":["Django ORM 같은 사용 사례","__init_subclass__ 대안"],"commonMistakes":["메타클래스를 일반적인 상속과 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6BSCPAESRTV4VH852Q', 'Python', 'INTERMEDIATE', 'PRESET', '파이썬의 MRO(메서드 해석 순서)와 다중 상속, super()를 설명하세요.', '{"mustInclude":["C3 선형화로 메서드 탐색 순서를 결정","super()는 MRO에서 다음 클래스를 가리킴","다이아몬드 상속 문제를 해결"],"shouldInclude":["__mro__ 확인","믹스인 패턴"],"commonMistakes":["super()가 항상 직접 부모만 가리킨다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6C3C51J86DZY12EFWP', 'Python', 'INTERMEDIATE', 'PRESET', '파이썬에서 메모리 사용을 줄이는 방법(__slots__, 제너레이터 등)을 설명하세요.', '{"mustInclude":["__slots__로 인스턴스의 __dict__ 제거","제너레이터로 지연 평가","배열·NumPy 같은 압축된 자료구조 사용"],"shouldInclude":["프로파일링(tracemalloc)","객체 풀링"],"commonMistakes":["__slots__를 쓰면 속성을 자유롭게 추가할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6D81CJQFN5RREY2GQG', 'Python', 'INTERMEDIATE', 'PRESET', '파이썬 성능을 분석하고 개선하는 방법을 설명하세요.', '{"mustInclude":["cProfile, line_profiler로 병목 구간을 먼저 측정","알고리즘과 자료구조 개선","C 확장, NumPy 벡터화, 캐싱(lru_cache)"],"shouldInclude":["I/O 대기 vs CPU 시간 구분","PyPy"],"commonMistakes":["측정 없이 추측으로 최적화하는 것이 효율적이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6ES8KWEFWJSCDZ883W', 'Python', 'INTERMEDIATE', 'PRESET', '약한 참조(weakref)와 순환 참조 문제를 설명하세요.', '{"mustInclude":["순환 참조는 참조 카운트만으로 해제되지 않음","weakref는 참조 횟수를 늘리지 않고 객체를 가리킴","캐시와 옵저버에서 메모리 누수 방지에 활용"],"shouldInclude":["gc.collect","WeakValueDictionary"],"commonMistakes":["약한 참조가 객체를 살려둔다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6FV9AMTYFX81ATR0KH', 'Python', 'INTERMEDIATE', 'PRESET', '파이썬 패키지의 의존성 관리와 배포 시 고려할 점을 설명하세요.', '{"mustInclude":["버전 고정과 잠금 파일로 재현 가능한 빌드","가상 환경과 컨테이너 활용","의존성 취약점 점검과 최소화"],"shouldInclude":["wheel과 sdist","pyproject.toml"],"commonMistakes":["의존성은 항상 최신 버전으로 자동 설치하는 것이 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6GWA73BG0T7H217YMH', 'Python', 'INTERMEDIATE', 'PRESET', '파이썬에서 단위 테스트와 모킹을 어떻게 구성하나요?', '{"mustInclude":["pytest나 unittest로 테스트 작성","외부 의존성은 mock으로 대체해 격리","픽스처로 준비·정리 코드 재사용"],"shouldInclude":["의존성 주입","테스트 커버리지"],"commonMistakes":["모킹을 많이 할수록 항상 더 신뢰할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6H14QMEM4S3XWPM6HZ', 'Python', 'INTERMEDIATE', 'PRESET', '파이썬 웹 프레임워크 Django, Flask, FastAPI를 비교하세요.', '{"mustInclude":["Django는 ORM·관리자 등을 포함한 풀스택 프레임워크","Flask는 가벼운 마이크로 프레임워크","FastAPI는 타입 힌트 기반의 비동기·자동 문서화 지원"],"shouldInclude":["WSGI와 ASGI","사용 사례별 선택"],"commonMistakes":["셋의 구조와 용도가 모두 같다고 설명"]}', NOW());

-- ============================================================
-- 언어 / JavaScript / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6JR0PZG71HDBSX98QQ', 'JavaScript', 'BEGINNER', 'PRESET', 'var, let, const의 차이를 설명하세요.', '{"mustInclude":["var는 함수 스코프이며 재선언 가능","let과 const는 블록 스코프","const는 재할당 불가"],"shouldInclude":["호이스팅과 TDZ","const 객체의 내부 변경 가능"],"commonMistakes":["const로 선언한 객체의 속성도 변경할 수 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6KZPP7NC2ZWVW8K6G2', 'JavaScript', 'BEGINNER', 'PRESET', '자바스크립트의 데이터 타입(원시 타입과 참조 타입)을 설명하세요.', '{"mustInclude":["원시 타입은 string, number, boolean, null, undefined, symbol, bigint","참조 타입은 객체(배열, 함수 포함)","원시 값은 값으로 복사되고 객체는 참조로 복사"],"shouldInclude":["typeof null이 ''object''인 이유","불변성"],"commonMistakes":["배열이 원시 타입이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6M8TFRP7CG03GJR1MX', 'JavaScript', 'BEGINNER', 'PRESET', '==와 ===의 차이를 설명하세요.', '{"mustInclude":["==는 타입을 변환해 비교","===는 타입 변환 없이 값과 타입을 모두 비교","일반적으로 ===를 권장"],"shouldInclude":["Falsy 값","NaN 비교"],"commonMistakes":["==가 타입까지 엄격하게 비교한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6NFH1BE3WA3XA5ZEV3', 'JavaScript', 'BEGINNER', 'PRESET', '호이스팅(hoisting)이란 무엇인가요?', '{"mustInclude":["선언이 스코프 최상단으로 끌어올려지는 것처럼 동작","var는 undefined로 초기화되어 선언 전에 접근 가능","let과 const는 선언 전 접근 시 오류(TDZ)"],"shouldInclude":["함수 선언문과 표현식의 차이","실행 컨텍스트의 생성 단계"],"commonMistakes":["let도 var처럼 undefined로 호이스팅되어 접근할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6PCFGSSFJ6FYHSSCBW', 'JavaScript', 'BEGINNER', 'PRESET', '함수 선언문, 함수 표현식, 화살표 함수의 차이를 설명하세요.', '{"mustInclude":["함수 선언문은 호이스팅되어 선언 전에 호출 가능","함수 표현식은 변수에 할당된 후에만 호출 가능","화살표 함수는 간결한 문법이며 this를 자체로 갖지 않음"],"shouldInclude":["arguments 객체","생성자로 사용 불가"],"commonMistakes":["화살표 함수도 자신의 this를 가진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6QRF25V06FXVZSXPJF', 'JavaScript', 'BEGINNER', 'PRESET', 'this 키워드는 어떻게 결정되나요?', '{"mustInclude":["호출 방식에 따라 this가 결정","메서드 호출은 해당 객체, 일반 함수는 전역(strict에서는 undefined)","call, apply, bind로 명시적 지정 가능"],"shouldInclude":["new 호출","화살표 함수의 상위 스코프 this"],"commonMistakes":["this는 함수가 정의된 위치에 따라 항상 고정된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6RYTQPDJCWYQYM9JG5', 'JavaScript', 'BEGINNER', 'PRESET', 'DOM이란 무엇이고 어떻게 조작하나요?', '{"mustInclude":["HTML 문서를 트리 구조 객체로 표현한 모델","querySelector 등으로 요소를 선택해 내용·스타일을 변경","이벤트 리스너로 사용자 동작 처리"],"shouldInclude":["가상 DOM과의 차이","리플로우와 리페인트"],"commonMistakes":["DOM이 HTML 파일 자체라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6SXNZXXHS45GRNA4XV', 'JavaScript', 'BEGINNER', 'PRESET', '이벤트 버블링과 캡처링을 설명하세요.', '{"mustInclude":["버블링은 이벤트가 하위 요소에서 상위 요소로 전파","캡처링은 상위에서 하위로 전파","stopPropagation으로 전파 중단"],"shouldInclude":["이벤트 위임","addEventListener의 capture 옵션"],"commonMistakes":["이벤트가 항상 대상 요소에만 전달된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6TFFY0H0JFNR2R1C95', 'JavaScript', 'BEGINNER', 'PRESET', '배열 메서드 map, filter, reduce를 설명하세요.', '{"mustInclude":["map은 각 원소를 변환한 새 배열을 반환","filter는 조건을 만족하는 원소만 새 배열로 반환","reduce는 원소를 하나의 값으로 누적"],"shouldInclude":["원본 배열을 변경하지 않음","forEach와의 차이"],"commonMistakes":["map이 원본 배열을 직접 수정한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6VQ1R8KSDZGYB3JJ1H', 'JavaScript', 'BEGINNER', 'PRESET', 'null과 undefined의 차이를 설명하세요.', '{"mustInclude":["undefined는 값이 할당되지 않은 상태","null은 값이 없음을 의도적으로 나타냄","typeof는 각각 ''undefined''와 ''object''"],"shouldInclude":["== 비교와 === 비교","옵셔널 체이닝과 널 병합"],"commonMistakes":["두 값이 완전히 같은 의미라고 설명"]}', NOW());

-- ============================================================
-- 언어 / JavaScript / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6WK2DPAWMYDJ9R86AY', 'JavaScript', 'ELEMENTARY', 'PRESET', '클로저(closure)란 무엇이고 어디에 쓰이나요?', '{"mustInclude":["함수가 선언될 때의 렉시컬 환경을 기억하는 것","외부 함수가 종료되어도 내부 함수가 외부 변수에 접근 가능","데이터 은닉, 카운터, 콜백에 사용"],"shouldInclude":["반복문과 var 클로저 문제","메모리 누수 주의"],"commonMistakes":["클로저는 외부 변수의 복사본을 가진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6X6XG0CXSPBC05776M', 'JavaScript', 'ELEMENTARY', 'PRESET', '프로토타입과 프로토타입 체인을 설명하세요.', '{"mustInclude":["모든 객체는 다른 객체(프로토타입)를 참조","속성을 찾지 못하면 프로토타입 체인을 따라 탐색","class는 프로토타입 상속의 문법적 설탕"],"shouldInclude":["Object.create","__proto__와 prototype의 차이"],"commonMistakes":["자바스크립트가 클래스 기반 상속만 지원한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6YPFY25Z5TG8480SPQ', 'JavaScript', 'ELEMENTARY', 'PRESET', '이벤트 루프와 콜 스택, 태스크 큐를 설명하세요.', '{"mustInclude":["자바스크립트는 단일 스레드로 콜 스택에서 코드를 실행","비동기 콜백은 큐에 쌓였다가 콜 스택이 비면 실행","마이크로태스크(Promise)가 매크로태스크(setTimeout)보다 먼저 실행"],"shouldInclude":["Web API","렌더링과의 관계"],"commonMistakes":["setTimeout 콜백이 지정한 시간 정확히 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY6ZNCYE7PPVV95DMT6D', 'JavaScript', 'ELEMENTARY', 'PRESET', 'Promise와 async/await를 설명하세요.', '{"mustInclude":["Promise는 비동기 작업의 완료나 실패를 나타내는 객체","then/catch로 처리하고 콜백 지옥을 완화","async/await는 Promise를 동기 코드처럼 작성"],"shouldInclude":["Promise.all","에러 처리(try/catch)"],"commonMistakes":["await가 전체 스레드를 멈춘다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7067XYE228D5E59ETF', 'JavaScript', 'ELEMENTARY', 'PRESET', '자바스크립트 모듈(ES Modules와 CommonJS)을 비교하세요.', '{"mustInclude":["ES Modules는 import/export로 정적 분석 가능","CommonJS는 require/module.exports이며 동기적 로딩","ESM은 트리 쉐이킹에 유리"],"shouldInclude":["브라우저와 Node의 지원","순환 참조 처리"],"commonMistakes":["두 모듈 시스템의 문법이 호환된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY71QNWV5DYC1NECJJBM', 'JavaScript', 'ELEMENTARY', 'PRESET', '얕은 복사와 깊은 복사를 설명하세요.', '{"mustInclude":["얕은 복사는 최상위만 복사하고 중첩 객체는 참조 공유","깊은 복사는 중첩 객체까지 복사","스프레드, Object.assign은 얕은 복사이며 structuredClone은 깊은 복사"],"shouldInclude":["JSON 방식의 한계","불변성 유지 패턴"],"commonMistakes":["스프레드 연산자가 중첩 객체까지 복사한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY72BBJ73P3WXBGDVDEH', 'JavaScript', 'ELEMENTARY', 'PRESET', '디스트럭처링, 스프레드, 나머지 연산자를 설명하세요.', '{"mustInclude":["디스트럭처링은 배열·객체에서 값을 변수로 풀어냄","스프레드는 배열·객체를 펼침","나머지(rest)는 남은 값을 하나로 모음"],"shouldInclude":["기본값 지정","함수 매개변수에서의 활용"],"commonMistakes":["스프레드와 나머지 연산자가 같은 역할이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY73KF0XWN00NXPWYPDT', 'JavaScript', 'ELEMENTARY', 'PRESET', '자바스크립트의 타입 변환(암묵적 형변환)과 주의할 점을 설명하세요.', '{"mustInclude":["연산 시 자동으로 타입이 변환됨","+ 연산은 문자열이 있으면 문자열 연결","Falsy 값과 NaN 처리 주의"],"shouldInclude":["명시적 변환(Number, String)","== 사용의 위험"],"commonMistakes":["''1'' + 1 의 결과가 숫자 2라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY74JBSBNG5VT4MD55QC', 'JavaScript', 'ELEMENTARY', 'PRESET', '고차 함수와 콜백 함수를 설명하세요.', '{"mustInclude":["고차 함수는 함수를 인자로 받거나 함수를 반환하는 함수","콜백 함수는 다른 함수에 전달되어 나중에 호출되는 함수","map, filter, 이벤트 핸들러가 대표 예"],"shouldInclude":["비동기 처리와 콜백 지옥","함수가 일급 객체인 이유"],"commonMistakes":["콜백 함수는 항상 비동기로 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY75EQJ7B4SFWV1HE1KN', 'JavaScript', 'ELEMENTARY', 'PRESET', 'Fetch API로 서버와 통신할 때 주의할 점을 설명하세요.', '{"mustInclude":["fetch는 HTTP 오류(404, 500)에서도 reject하지 않음","response.ok로 상태를 확인","json() 호출은 Promise를 반환하고 CORS 정책 적용"],"shouldInclude":["AbortController로 취소","쿠키 포함 옵션(credentials)"],"commonMistakes":["404 응답이면 fetch가 자동으로 예외를 던진다고 설명"]}', NOW());

-- ============================================================
-- 언어 / JavaScript / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY767PHYW7G049FWA6SN', 'JavaScript', 'INTERMEDIATE', 'PRESET', '마이크로태스크와 매크로태스크의 실행 순서를 코드 예시로 설명하세요.', '{"mustInclude":["콜 스택이 비면 마이크로태스크 큐를 모두 비운 뒤 다음 매크로태스크 실행","Promise.then, queueMicrotask는 마이크로태스크","setTimeout, setInterval, I/O는 매크로태스크"],"shouldInclude":["렌더링 시점","process.nextTick(Node)"],"commonMistakes":["setTimeout(0)이 Promise.then보다 먼저 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY77EM3EBDC78APGGJCZ', 'JavaScript', 'INTERMEDIATE', 'PRESET', '자바스크립트에서 메모리 누수가 발생하는 경우와 해결 방법을 설명하세요.', '{"mustInclude":["해제되지 않은 이벤트 리스너와 타이머","의도치 않은 전역 변수와 클로저의 큰 객체 참조","분리된 DOM 노드 참조"],"shouldInclude":["WeakMap/WeakRef","개발자 도구 힙 스냅샷"],"commonMistakes":["자바스크립트는 GC가 있어 메모리 누수가 발생하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY78291B0605AZCAV5RM', 'JavaScript', 'INTERMEDIATE', 'PRESET', '가비지 컬렉션은 어떤 방식으로 동작하나요?', '{"mustInclude":["루트에서 도달 가능한 객체는 유지","마크 앤 스윕으로 도달 불가능한 객체 회수","세대별 수집과 증분·동시 수집으로 정지 시간 감소"],"shouldInclude":["참조 카운팅의 순환 참조 문제","V8 엔진"],"commonMistakes":["참조 카운트가 0이 되는 즉시 반드시 메모리가 해제된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY79CFKCE4A42EZ1N1HY', 'JavaScript', 'INTERMEDIATE', 'PRESET', '디바운스와 스로틀의 차이와 구현을 설명하세요.', '{"mustInclude":["디바운스는 마지막 이벤트 후 일정 시간이 지나면 한 번 실행","스로틀은 일정 시간 간격으로 최대 한 번 실행","검색 입력은 디바운스, 스크롤은 스로틀"],"shouldInclude":["클로저와 타이머 사용","leading/trailing 옵션"],"commonMistakes":["두 기법이 동작이 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7AEFZ02EJF3G6FTVA6', 'JavaScript', 'INTERMEDIATE', 'PRESET', '제너레이터와 이터레이터 프로토콜을 설명하세요.', '{"mustInclude":["이터레이터는 next()가 {value, done}을 반환","제너레이터는 yield로 실행을 일시 중지·재개","for...of는 Symbol.iterator를 사용"],"shouldInclude":["지연 평가","async 제너레이터"],"commonMistakes":["제너레이터가 한 번에 모든 값을 계산한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7BEE9TS6PZP249K2KK', 'JavaScript', 'INTERMEDIATE', 'PRESET', '웹 보안(XSS, CSRF)과 프런트엔드 대응 방법을 설명하세요.', '{"mustInclude":["XSS는 악성 스크립트 삽입이며 출력 이스케이프와 CSP로 방어","CSRF는 인증된 사용자의 요청 위조이며 SameSite 쿠키와 토큰으로 방어","토큰을 localStorage에 저장하면 XSS에 취약"],"shouldInclude":["HttpOnly 쿠키","innerHTML 사용 주의"],"commonMistakes":["프런트엔드에서는 보안 위협을 고려할 필요가 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7CAXKYVJB2JYWEH1V9', 'JavaScript', 'INTERMEDIATE', 'PRESET', '렌더링 성능 최적화(리플로우, 리페인트, 레이아웃 스래싱)를 설명하세요.', '{"mustInclude":["레이아웃을 바꾸는 속성은 리플로우를 유발","읽기와 쓰기를 섞으면 레이아웃 스래싱","transform, opacity는 컴포지팅으로 비용이 적음"],"shouldInclude":["requestAnimationFrame","DocumentFragment"],"commonMistakes":["스타일 변경은 모두 같은 비용이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7DJ5G6D5V3VRZ15AX0', 'JavaScript', 'INTERMEDIATE', 'PRESET', 'Proxy와 Reflect, Symbol은 무엇이고 언제 쓰나요?', '{"mustInclude":["Proxy는 객체의 기본 동작(get, set 등)을 가로챔","Reflect는 객체 연산을 함수로 제공","Symbol은 고유한 값으로 속성 충돌 방지"],"shouldInclude":["Vue의 반응성","내장 심볼(Symbol.iterator)"],"commonMistakes":["Proxy가 원본 객체를 복사한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7E83S1ZNQ7443YR57Z', 'JavaScript', 'INTERMEDIATE', 'PRESET', 'Web Worker와 서비스 워커의 차이를 설명하세요.', '{"mustInclude":["Web Worker는 메인 스레드와 분리된 백그라운드 스레드로 무거운 계산 처리","서비스 워커는 네트워크 요청을 가로채 캐싱·오프라인·푸시를 담당","둘 다 DOM에 직접 접근 불가"],"shouldInclude":["메시지 통신(postMessage)","PWA"],"commonMistakes":["Web Worker에서 DOM을 직접 조작할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7FAFRYA0QAF853RC4K', 'JavaScript', 'INTERMEDIATE', 'PRESET', '번들러(Webpack, Vite)와 트랜스파일러(Babel)의 역할을 설명하세요.', '{"mustInclude":["번들러는 여러 모듈을 의존성 순서로 묶어 최적화","Babel은 최신 문법을 호환되는 코드로 변환","Vite는 개발 시 네이티브 ESM으로 빠른 서버 제공"],"shouldInclude":["트리 쉐이킹과 코드 스플리팅","소스맵"],"commonMistakes":["번들러와 트랜스파일러가 같은 도구라고 설명"]}', NOW());

-- ============================================================
-- 언어 / TypeScript / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7GDWQ0RW2EMC4J1K6X', 'TypeScript', 'BEGINNER', 'PRESET', '타입스크립트란 무엇이고 자바스크립트와 어떻게 다른가요?', '{"mustInclude":["자바스크립트에 정적 타입 시스템을 추가한 상위 집합","컴파일 시 타입을 검사하고 자바스크립트로 변환","런타임에는 타입 정보가 남지 않음"],"shouldInclude":["IDE 자동 완성과 리팩터링","점진적 도입"],"commonMistakes":["타입스크립트가 브라우저에서 직접 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7H0SPXKNVYBKZMMBZ4', 'TypeScript', 'BEGINNER', 'PRESET', '기본 타입(string, number, boolean, null, undefined, any, unknown)을 설명하세요.', '{"mustInclude":["string, number, boolean은 원시 타입","any는 타입 검사를 끔","unknown은 사용 전에 타입을 좁혀야 하는 안전한 타입"],"shouldInclude":["never와 void","strictNullChecks"],"commonMistakes":["any와 unknown이 같은 의미라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7JZCH4APP89C494Z39', 'TypeScript', 'BEGINNER', 'PRESET', 'interface와 type의 차이를 설명하세요.', '{"mustInclude":["둘 다 객체 형태를 정의할 수 있음","interface는 선언 병합과 extends가 가능","type은 유니온·교차·튜플 같은 다양한 타입 별칭 가능"],"shouldInclude":["확장 방식 차이","일관된 사용 규칙"],"commonMistakes":["type은 객체 타입을 정의할 수 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7KPWF21V91GYTXSRE2', 'TypeScript', 'BEGINNER', 'PRESET', '유니온 타입과 교차 타입을 설명하세요.', '{"mustInclude":["유니온(A | B)은 여러 타입 중 하나","교차(A & B)는 모든 타입의 속성을 모두 만족","유니온은 타입 좁히기가 필요"],"shouldInclude":["리터럴 유니온","구별된 유니온"],"commonMistakes":["교차 타입이 둘 중 하나의 타입이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7M3NP7MRN1AG9AVXY4', 'TypeScript', 'BEGINNER', 'PRESET', '타입 추론이란 무엇인가요?', '{"mustInclude":["명시하지 않아도 값으로 타입을 자동 결정","변수 초기화와 함수 반환값에서 추론","필요한 곳에는 명시해 의도를 분명히"],"shouldInclude":["const 리터럴 추론","문맥적 타이핑"],"commonMistakes":["타입 추론 때문에 타입 검사가 일어나지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7N9RWS5GDSTNPRQ1GN', 'TypeScript', 'BEGINNER', 'PRESET', '옵셔널 프로퍼티(?)와 readonly를 설명하세요.', '{"mustInclude":["?는 속성이 없어도 되는 선택 속성","readonly는 초기화 후 재할당 불가","옵셔널 속성은 undefined일 수 있음"],"shouldInclude":["Readonly<T> 유틸리티","얕은 불변성"],"commonMistakes":["readonly가 객체 내부까지 깊게 불변으로 만든다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7P8YVX8BEC4DHVFF43', 'TypeScript', 'BEGINNER', 'PRESET', '열거형(enum)을 설명하세요.', '{"mustInclude":["이름이 있는 상수 집합을 정의","숫자 enum과 문자열 enum","일반 enum은 컴파일 후 런타임 객체로 남음(const enum은 인라인되어 사라짐)"],"shouldInclude":["const enum","유니온 리터럴 타입과의 비교"],"commonMistakes":["일반 enum도 컴파일 후 흔적 없이 사라진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7QC0SEAQ0CCZYTJGAV', 'TypeScript', 'BEGINNER', 'PRESET', '함수의 매개변수와 반환 타입을 어떻게 지정하나요?', '{"mustInclude":["매개변수와 반환값에 타입 주석 사용","선택 매개변수와 기본값","반환값이 없으면 void"],"shouldInclude":["함수 타입 표현식","오버로드 시그니처"],"commonMistakes":["반환 타입은 반드시 명시해야 컴파일된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7RVJ0E35CMYSQS9AP7', 'TypeScript', 'BEGINNER', 'PRESET', '타입 단언(as)은 무엇이고 언제 사용하나요?', '{"mustInclude":["컴파일러에 값의 타입을 개발자가 알려줌","런타임 검사나 변환은 일어나지 않음","잘못 쓰면 타입 안전성이 깨짐"],"shouldInclude":["non-null 단언(!)","타입 가드로 대체"],"commonMistakes":["타입 단언이 실제 값의 타입을 변환한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7SDCQNYMV8W83EWERJ', 'TypeScript', 'BEGINNER', 'PRESET', '배열과 튜플 타입의 차이를 설명하세요.', '{"mustInclude":["배열은 같은 타입의 원소가 가변 길이로 나열","튜플은 (타입 수준에서) 길이와 각 위치의 타입이 고정","튜플은 위치별 의미가 있는 값에 사용"],"shouldInclude":["readonly 배열","레이블 있는 튜플"],"commonMistakes":["튜플 타입도 배열처럼 길이 제한 없이 아무 타입이나 넣을 수 있다고 설명"]}', NOW());

-- ============================================================
-- 언어 / TypeScript / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7TFM1VXWZ9P3F2F16J', 'TypeScript', 'ELEMENTARY', 'PRESET', '제네릭(Generics)은 무엇이고 왜 사용하나요?', '{"mustInclude":["타입을 매개변수로 받아 재사용 가능한 코드를 작성","any 없이 타입 정보를 유지","함수·인터페이스·클래스에 적용"],"shouldInclude":["제약 조건(extends)","기본 타입 매개변수"],"commonMistakes":["제네릭이 any와 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7V05P967C3RF6RBTB1', 'TypeScript', 'ELEMENTARY', 'PRESET', 'any와 unknown, never의 차이를 설명하세요.', '{"mustInclude":["any는 모든 검사를 우회","unknown은 값을 쓰기 전에 좁혀야 함","never는 도달할 수 없는 값의 타입"],"shouldInclude":["완전성 검사","예외를 던지는 함수의 반환 타입"],"commonMistakes":["unknown 타입 값을 바로 메서드 호출에 쓸 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7W8TT34FR9NDJ49AEX', 'TypeScript', 'ELEMENTARY', 'PRESET', '타입 가드(Type Guard)와 타입 좁히기를 설명하세요.', '{"mustInclude":["typeof, instanceof, in 연산자로 타입을 좁힘","사용자 정의 타입 가드(is)","구별된 유니온에서 공통 속성으로 분기"],"shouldInclude":["null 체크","단언 함수"],"commonMistakes":["타입 가드가 런타임에 아무 검사도 하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7XHJ9DHH8ZXZZ7TNSK', 'TypeScript', 'ELEMENTARY', 'PRESET', '유틸리티 타입(Partial, Pick, Omit, Record, Readonly)을 설명하세요.', '{"mustInclude":["Partial은 모든 속성을 선택으로 만듦","Pick은 일부 속성만 선택하고 Omit은 일부를 제외","Record는 키와 값 타입으로 객체 타입 생성"],"shouldInclude":["Required","ReturnType, Parameters"],"commonMistakes":["Partial이 속성을 삭제한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7YDMZT2MWNC0DWFNKA', 'TypeScript', 'ELEMENTARY', 'PRESET', 'tsconfig.json에서 strict 옵션은 무엇을 켜나요?', '{"mustInclude":["strictNullChecks, noImplicitAny 등 엄격한 검사 묶음","null과 undefined를 별도 타입으로 취급","암묵적 any를 금지"],"shouldInclude":["점진적 마이그레이션","noUncheckedIndexedAccess"],"commonMistakes":["strict를 켜면 런타임 성능이 달라진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY7ZMMBH6DS980Q8XK3S', 'TypeScript', 'ELEMENTARY', 'PRESET', '타입스크립트의 클래스(접근 제어자, abstract)를 설명하세요.', '{"mustInclude":["public, private, protected 접근 제어자","생성자 매개변수 프로퍼티","abstract 클래스는 직접 인스턴스를 만들 수 없음"],"shouldInclude":["implements와 extends","private과 #private의 차이"],"commonMistakes":["private 접근 제어자가 런타임에도 강제된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY801P252HPM89HHV0GP', 'TypeScript', 'ELEMENTARY', 'PRESET', '구조적 타이핑(structural typing)이란 무엇인가요?', '{"mustInclude":["이름이 아니라 구조(속성)가 호환되면 같은 타입으로 취급","필요한 속성을 가진 객체는 인터페이스를 명시하지 않아도 할당 가능","객체 리터럴에는 초과 속성 검사"],"shouldInclude":["명목적 타이핑과의 비교","브랜드 타입"],"commonMistakes":["클래스 이름이 같아야만 할당할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY81DFFFBZ8FV5T378WS', 'TypeScript', 'ELEMENTARY', 'PRESET', '함수 오버로드와 선택적 매개변수를 비교하세요.', '{"mustInclude":["오버로드는 여러 호출 시그니처를 선언해 입력에 따라 다른 반환 타입 제공","구현 시그니처는 외부에 노출되지 않음","선택 매개변수는 하나의 시그니처에서 생략 가능"],"shouldInclude":["유니온 타입으로 대체","제네릭 사용"],"commonMistakes":["오버로드된 구현이 여러 개 독립적으로 존재한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY82Z5KBXEJ16B640BZM', 'TypeScript', 'ELEMENTARY', 'PRESET', '타입스크립트에서 비동기 코드(Promise, async/await)에 타입을 어떻게 지정하나요?', '{"mustInclude":["async 함수의 반환 타입은 Promise<T>","await는 Promise<T>를 T로 풀어냄","async 함수 안의 오류는 try/catch로 처리"],"shouldInclude":["Awaited 타입","Promise.all의 튜플 타입","strict에서 catch의 에러는 unknown이므로 좁혀서 사용"],"commonMistakes":["async 함수가 T를 직접 반환한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY83ETMK4BVY8CNEMQJC', 'TypeScript', 'ELEMENTARY', 'PRESET', '모듈 시스템에서 타입만 가져오는 방법(import type)을 설명하세요.', '{"mustInclude":["import type은 컴파일 후 제거되어 런타임 의존성이 없음","순환 참조와 번들 크기 문제 완화","isolatedModules에서는 타입 재export에 export type이 필요하고, verbatimModuleSyntax에서는 타입 전용 import에 import type이 필수"],"shouldInclude":["export type","verbatimModuleSyntax"],"commonMistakes":["import type이 런타임에 모듈을 로드한다고 설명"]}', NOW());

-- ============================================================
-- 언어 / TypeScript / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY84SMJ96HNBD41YE07V', 'TypeScript', 'INTERMEDIATE', 'PRESET', '조건부 타입과 infer를 설명하세요.', '{"mustInclude":["T extends U ? X : Y 형태로 타입을 조건에 따라 결정","infer로 조건 안에서 타입을 추출","분배적 조건부 타입(유니온에 분배)"],"shouldInclude":["ReturnType 구현","never로 필터링"],"commonMistakes":["조건부 타입이 런타임에 분기한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY85B1JBPQ1SX0SHDFR7', 'TypeScript', 'INTERMEDIATE', 'PRESET', '매핑된 타입(Mapped Types)과 키 리매핑을 설명하세요.', '{"mustInclude":["{[K in keyof T]: ...} 형태로 기존 타입의 속성을 변환","수정자(readonly, ?)를 추가·제거 가능","as 절로 키 이름 변경과 필터링"],"shouldInclude":["Partial, Readonly 구현","템플릿 리터럴 타입"],"commonMistakes":["매핑된 타입이 런타임 객체를 변환한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY86QK09G2NVA101BG46', 'TypeScript', 'INTERMEDIATE', 'PRESET', '구별된 유니온(Discriminated Union)과 완전성 검사를 설명하세요.', '{"mustInclude":["공통 리터럴 속성(태그)으로 유니온의 각 경우를 구분","switch에서 타입이 좁혀짐","never 할당으로 처리 누락을 컴파일 시 검출"],"shouldInclude":["상태 모델링","default 분기에서 assertNever"],"commonMistakes":["태그 속성 없이도 항상 좁혀진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY87F22FDTG0HP4D33YK', 'TypeScript', 'INTERMEDIATE', 'PRESET', '공변성과 반공변성을 함수 타입 예시로 설명하세요.', '{"mustInclude":["반환 타입은 공변(더 구체적인 타입 허용)","매개변수는 반공변(더 넓은 타입 허용)","strictFunctionTypes에서 엄격히 검사"],"shouldInclude":["메서드 축약 표기의 예외","any 사용 위험"],"commonMistakes":["함수 매개변수는 더 구체적인 타입으로 좁혀도 항상 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY88S4TZJ8HW90DFREDF', 'TypeScript', 'INTERMEDIATE', 'PRESET', '타입 안전한 API 클라이언트를 설계할 때 런타임 검증이 필요한 이유를 설명하세요.', '{"mustInclude":["타입은 컴파일 시에만 존재해 외부 데이터의 형태를 보장하지 않음","zod 같은 스키마 검증으로 런타임 확인","스키마에서 타입을 추론해 중복 제거"],"shouldInclude":["API 스키마 공유(OpenAPI)","unknown으로 받고 검증 후 사용"],"commonMistakes":["타입을 선언하면 서버 응답이 항상 그 형태라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY89HK11H8SE4DG9M9V1', 'TypeScript', 'INTERMEDIATE', 'PRESET', '템플릿 리터럴 타입과 const assertion을 설명하세요.', '{"mustInclude":["템플릿 리터럴 타입은 문자열 조합 타입을 만듦","as const는 리터럴 타입과 readonly로 추론","라우트·이벤트 이름 같은 문자열 규칙 표현"],"shouldInclude":["satisfies 연산자","Uppercase 등 내장 문자열 유틸"],"commonMistakes":["as const가 런타임에 객체를 동결한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8AJ8JTD8CM7H0W282X', 'TypeScript', 'INTERMEDIATE', 'PRESET', '선언 병합(declaration merging)과 모듈 보강을 설명하세요.', '{"mustInclude":["같은 이름의 interface 선언이 하나로 합쳐짐","기존 라이브러리 타입을 declare module로 확장","전역 타입 확장(declare global)"],"shouldInclude":["네임스페이스 병합","Express Request 확장 예"],"commonMistakes":["type 별칭도 같은 이름으로 병합된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8B0Y2CCB1GGND1KXQ1', 'TypeScript', 'INTERMEDIATE', 'PRESET', '타입스크립트 프로젝트의 빌드 성능 문제와 해결 방법을 설명하세요.', '{"mustInclude":["증분 빌드와 프로젝트 참조(composite)","타입 검사와 트랜스파일 분리(swc, esbuild)","복잡한 조건부·재귀 타입 지양"],"shouldInclude":["skipLibCheck","모노레포 구성"],"commonMistakes":["타입 검사를 끄면 항상 안전하게 빌드가 빨라진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8CQZBP4RVYEBCF903A', 'TypeScript', 'INTERMEDIATE', 'PRESET', '브랜드 타입(Branded Type)은 무엇이고 어떤 문제를 해결하나요?', '{"mustInclude":["구조가 같은 원시 타입(예: UserId와 OrderId)을 구분","교차 타입으로 가짜 태그를 붙여 혼용을 방지","런타임 비용 없음"],"shouldInclude":["생성 함수로 검증","구조적 타이핑의 한계"],"commonMistakes":["브랜드 타입이 런타임에 값을 구분한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8D7DAW1MM7ANQG63B0', 'TypeScript', 'INTERMEDIATE', 'PRESET', '프로젝트에서 any를 줄이는 전략을 설명하세요.', '{"mustInclude":["unknown과 타입 가드로 대체","제네릭과 적절한 추상화로 재사용","ESLint 규칙(no-explicit-any)과 점진적 마이그레이션"],"shouldInclude":["타입 선언 파일(.d.ts) 작성","// @ts-expect-error 활용"],"commonMistakes":["any를 쓰면 생산성이 항상 좋아진다고 설명"]}', NOW());

-- ============================================================
-- 언어 / CppLang / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8EERHH0BNMP89783TD', 'CppLang', 'BEGINNER', 'PRESET', 'C++에서 포인터와 참조의 차이를 설명하세요.', '{"mustInclude":["포인터는 주소를 저장하는 변수이며 nullptr이 가능하고 재지정할 수 있음","참조는 기존 변수의 별칭이며 선언 시 초기화해야 하고 재바인딩 불가","참조는 null일 수 없음"],"shouldInclude":["함수 인자 전달 방식","참조가 내부적으로 포인터로 구현될 수 있음"],"commonMistakes":["참조도 나중에 다른 변수를 가리키도록 바꿀 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8FKSV8ENQXC5SYTXER', 'CppLang', 'BEGINNER', 'PRESET', '스택 메모리와 힙 메모리의 차이를 설명하세요.', '{"mustInclude":["스택은 지역 변수가 자동으로 할당·해제","힙은 new/delete로 직접 관리","힙을 해제하지 않으면 메모리 누수"],"shouldInclude":["스택 오버플로","스마트 포인터로 관리"],"commonMistakes":["힙 메모리도 함수가 끝나면 자동으로 해제된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8GF597WXBJCK2RKH18', 'CppLang', 'BEGINNER', 'PRESET', 'new/delete와 malloc/free의 차이를 설명하세요.', '{"mustInclude":["new는 객체를 만들면서 생성자를 호출","malloc은 메모리만 할당하고 생성자를 호출하지 않음","new는 연산자이며 타입 안전, malloc은 void*를 반환"],"shouldInclude":["new[]와 delete[]의 짝","실패 시 동작 차이(예외 vs NULL)"],"commonMistakes":["malloc으로 만든 메모리를 delete로 해제해도 된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8H0E6JYQZX5MWJCVS7', 'CppLang', 'BEGINNER', 'PRESET', '클래스와 구조체(struct)의 차이를 설명하세요.', '{"mustInclude":["기본 접근 제어가 struct는 public, class는 private","기능상 거의 동일하고 상속 기본 접근도 같은 규칙을 따름","관례상 struct는 단순 데이터, class는 동작을 가진 객체"],"shouldInclude":["C의 struct와의 차이","POD 타입"],"commonMistakes":["struct는 멤버 함수를 가질 수 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8J9GKAFM8GJWVRXT1P', 'CppLang', 'BEGINNER', 'PRESET', '생성자와 소멸자를 설명하세요.', '{"mustInclude":["생성자는 객체 생성 시 초기화","소멸자는 객체 소멸 시 자원 정리","멤버 초기화 리스트 사용"],"shouldInclude":["기본 생성자","RAII와의 관계"],"commonMistakes":["소멸자를 명시적으로 호출해야만 실행된다고 설명(일반 객체)"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8KWV9HSXB9VJTYD53V', 'CppLang', 'BEGINNER', 'PRESET', 'const 키워드의 쓰임을 설명하세요.', '{"mustInclude":["값을 변경할 수 없는 변수를 선언","const 멤버 함수는 객체 상태를 변경하지 않음","const 참조 전달로 복사 없이 읽기 전용 접근"],"shouldInclude":["포인터와 const의 위치(const int*, int* const)","constexpr"],"commonMistakes":["const 변수는 컴파일 시점 상수와 항상 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8MV4R4E42Z88W11K1B', 'CppLang', 'BEGINNER', 'PRESET', '함수 오버로딩과 기본 인자를 설명하세요.', '{"mustInclude":["같은 이름에 매개변수가 다른 함수를 여러 개 정의","반환 타입만 다르면 오버로딩 불가","기본 인자는 호출 시 생략된 값을 채움"],"shouldInclude":["이름 맹글링","모호한 호출 문제"],"commonMistakes":["반환 타입만 다르게 해서 오버로딩할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8NSXR41NHXA9PT5PBP', 'CppLang', 'BEGINNER', 'PRESET', '헤더 파일과 소스 파일, include 가드를 설명하세요.', '{"mustInclude":["헤더에는 선언, 소스에는 정의","#include는 전처리 단계에서 파일 내용을 삽입","include 가드(#pragma once)로 중복 포함 방지"],"shouldInclude":["컴파일과 링크 과정","ODR(단일 정의 규칙)"],"commonMistakes":["헤더 파일에 함수 정의를 넣어도 항상 문제가 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8PPAMBDKXS91WSAXKV', 'CppLang', 'BEGINNER', 'PRESET', 'C++의 STL에서 vector, list, map의 특징을 설명하세요.', '{"mustInclude":["vector는 연속 메모리의 동적 배열","list는 이중 연결 리스트","map은 키로 정렬된 균형 트리 기반 연관 컨테이너"],"shouldInclude":["unordered_map(해시)","반복자(iterator)"],"commonMistakes":["vector가 중간 삽입도 항상 O(1)이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8Q5S5Y1SWRMQ0G6NQM', 'CppLang', 'BEGINNER', 'PRESET', 'namespace와 using 선언을 설명하세요.', '{"mustInclude":["이름 충돌을 막는 범위 구분","std::처럼 범위 지정자로 접근","using namespace는 헤더에서 피하는 것이 좋음"],"shouldInclude":["익명 네임스페이스","using 선언과 지시문의 차이"],"commonMistakes":["헤더 파일에서 using namespace std를 써도 문제가 없다고 설명"]}', NOW());

-- ============================================================
-- 언어 / CppLang / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8R3C4FTKKA256TGS63', 'CppLang', 'ELEMENTARY', 'PRESET', 'RAII란 무엇이고 왜 중요한가요?', '{"mustInclude":["자원의 획득을 객체 초기화에, 해제를 소멸자에 묶는 기법","예외가 발생해도 스코프를 벗어나면 자원이 해제됨","스마트 포인터, lock_guard가 대표 예"],"shouldInclude":["메모리 누수 방지","복사·이동 규칙(Rule of Five)"],"commonMistakes":["RAII는 가비지 컬렉션과 같은 방식이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8S9PSBGYEPACGPEXJY', 'CppLang', 'ELEMENTARY', 'PRESET', '스마트 포인터(unique_ptr, shared_ptr, weak_ptr)를 설명하세요.', '{"mustInclude":["unique_ptr은 단독 소유이며 복사 불가, 이동 가능","shared_ptr은 참조 카운트로 공유 소유","weak_ptr은 소유권 없이 shared_ptr 순환 참조를 방지"],"shouldInclude":["make_unique, make_shared","순환 참조 사례"],"commonMistakes":["shared_ptr만 쓰면 순환 참조도 자동으로 해제된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8TY431ZQ0XAEEZ9B4C', 'CppLang', 'ELEMENTARY', 'PRESET', '가상 함수와 다형성, 가상 소멸자를 설명하세요.', '{"mustInclude":["virtual 함수는 객체의 실제 타입에 따라 런타임에 호출","vtable로 동작","기반 클래스 포인터로 삭제할 때 가상 소멸자가 필요"],"shouldInclude":["순수 가상 함수와 추상 클래스","override 키워드"],"commonMistakes":["소멸자는 virtual이 아니어도 항상 파생 클래스 소멸자까지 호출된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8V2R6PTM8P8A4NKRJZ', 'CppLang', 'ELEMENTARY', 'PRESET', '복사 생성자와 대입 연산자, 얕은 복사와 깊은 복사를 설명하세요.', '{"mustInclude":["기본 복사는 멤버를 그대로 복사(얕은 복사)","포인터 멤버가 있으면 깊은 복사를 직접 구현","이중 해제와 메모리 누수 방지"],"shouldInclude":["Rule of Three","copy-and-swap"],"commonMistakes":["기본 복사 생성자가 포인터가 가리키는 대상까지 복사한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8WVDREKKZ1MFSAYD6N', 'CppLang', 'ELEMENTARY', 'PRESET', 'lvalue와 rvalue, 이동 의미론(move semantics)을 설명하세요.', '{"mustInclude":["값 범주는 값이 아니라 표현식의 속성이며 lvalue, prvalue, xvalue로 구분되고 xvalue도 rvalue에 포함됨","이동은 자원을 복사하지 않고 소유권을 넘김","std::move는 rvalue로의 형변환일 뿐 이동을 수행하지 않음"],"shouldInclude":["lvalue는 이름과 주소가 있는 표현식, rvalue는 임시 객체처럼 이동해도 되는 표현식","이동 생성자와 이동 대입","완벽한 전달(perfect forwarding)"],"commonMistakes":["std::move가 객체를 즉시 이동시킨다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8X2DYEWZT51WX9X020', 'CppLang', 'ELEMENTARY', 'PRESET', '템플릿(template)이란 무엇인가요?', '{"mustInclude":["타입을 매개변수로 받는 제네릭 코드","컴파일 시점에 타입별로 코드가 생성","함수 템플릿과 클래스 템플릿"],"shouldInclude":["템플릿 특수화","컴파일 시간·코드 크기 증가"],"commonMistakes":["템플릿이 런타임에 타입을 결정한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8YNZH9QWFRW08GXJM1', 'CppLang', 'ELEMENTARY', 'PRESET', 'STL 컨테이너의 시간 복잡도(vector, deque, list, set, unordered_map)를 비교하세요.', '{"mustInclude":["vector는 임의 접근 O(1), 중간 삽입 O(N)","set/map은 균형 트리로 O(log N)","unordered_map은 평균 O(1), 최악 O(N)"],"shouldInclude":["반복자 무효화","상황별 컨테이너 선택"],"commonMistakes":["list가 임의 접근 O(1)을 제공한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY8ZWANRV7ESC7HMSCBA', 'CppLang', 'ELEMENTARY', 'PRESET', '예외 처리(try, catch, throw)와 noexcept를 설명하세요.', '{"mustInclude":["예외를 throw하면 스택을 풀면서 catch를 찾음","소멸자는 예외를 던지지 않아야 함","noexcept는 예외를 던지지 않는다는 계약"],"shouldInclude":["예외 안전성 보장 수준","RAII와의 결합"],"commonMistakes":["예외가 발생하면 스택에 있는 객체의 소멸자가 호출되지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY90PQCKHFNB89JHY6AB', 'CppLang', 'ELEMENTARY', 'PRESET', 'static 키워드의 여러 쓰임을 설명하세요.', '{"mustInclude":["함수 내부 static 변수는 호출 간 값을 유지","클래스의 static 멤버는 객체가 아닌 클래스에 속함","파일 범위의 static은 내부 링크"],"shouldInclude":["static 초기화 순서 문제","정적 지역 변수의 스레드 안전 초기화"],"commonMistakes":["static 멤버 변수는 객체마다 따로 존재한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY91DKTGVZ7DQF0DN90A', 'CppLang', 'ELEMENTARY', 'PRESET', 'const 정확성과 mutable, 그리고 const 멤버 함수를 설명하세요.', '{"mustInclude":["const 객체는 const 멤버 함수만 호출 가능","mutable 멤버는 const 함수 안에서도 수정 가능","논리적 상수성과 물리적 상수성"],"shouldInclude":["const_cast의 위험","캐시·락 같은 용도"],"commonMistakes":["const 멤버 함수 안에서는 어떤 멤버도 수정할 수 없다고 설명"]}', NOW());

-- ============================================================
-- 언어 / CppLang / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY92K80K5FB2YMK4MZGS', 'CppLang', 'INTERMEDIATE', 'PRESET', 'Rule of Three/Five/Zero를 설명하세요.', '{"mustInclude":["소멸자·복사 생성자·복사 대입 중 하나를 직접 정의하면 나머지도 필요(Rule of Three)","이동 생성자·이동 대입을 포함하면 Rule of Five","자원을 스마트 포인터 등에 맡겨 아무것도 정의하지 않는 것이 Rule of Zero"],"shouldInclude":["= default, = delete","자원 관리 클래스 설계"],"commonMistakes":["소멸자만 정의해도 복사가 항상 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY933ZSSZ65YQXPH7MM5', 'CppLang', 'INTERMEDIATE', 'PRESET', '가상 함수 테이블(vtable)과 vptr은 어떻게 동작하나요?', '{"mustInclude":["클래스마다 가상 함수 포인터 테이블이 있고 객체는 vptr을 가짐","호출 시 vptr을 통해 실제 구현을 간접 호출","다중 상속에서는 vptr이 여러 개일 수 있음"],"shouldInclude":["생성자·소멸자 중 가상 호출 동작","가상 호출의 비용"],"commonMistakes":["생성자 안에서 가상 함수를 호출하면 항상 파생 클래스의 구현이 호출된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY94Q6X4N2JT423PC4SY', 'CppLang', 'INTERMEDIATE', 'PRESET', 'C++ 메모리 모델과 atomic, memory_order를 설명하세요.', '{"mustInclude":["여러 스레드의 공유 변수 접근은 데이터 경쟁 시 정의되지 않은 동작","std::atomic은 원자적 연산과 가시성을 제공","memory_order로 재정렬 제약을 조절"],"shouldInclude":["relaxed, acquire, release","mutex와의 비교"],"commonMistakes":["volatile이 스레드 동기화를 보장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY956QNVDQ5Z6P5NB2EJ', 'CppLang', 'INTERMEDIATE', 'PRESET', '완벽한 전달(perfect forwarding)과 유니버설 레퍼런스를 설명하세요.', '{"mustInclude":["함수 호출 시 추론되는 cv 비한정 타입 매개변수 T에 대한 T&&만 전달 참조이며 lvalue와 rvalue를 모두 받음(클래스 템플릿 매개변수처럼 추론되지 않는 T&&는 일반 rvalue 참조)","std::forward로 값 범주를 유지하며 전달","래퍼 함수에서 불필요한 복사 방지"],"shouldInclude":["참조 축약 규칙","const T&&는 전달 참조가 아님","emplace_back"],"commonMistakes":["추론되는 T&&도 항상 rvalue 참조라고 설명","T&&라고 쓰기만 하면 추론 여부와 관계없이 항상 전달 참조가 된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY96D9EHWQY5HK0RPN36', 'CppLang', 'INTERMEDIATE', 'PRESET', '정의되지 않은 동작(undefined behavior)의 예와 위험을 설명하세요.', '{"mustInclude":["널 포인터 역참조, 범위를 벗어난 접근, 부호 있는 정수 오버플로","컴파일러가 최적화로 예상과 다른 코드를 만들 수 있음","정의되지 않은 동작은 크래시 없이 조용히 잘못된 결과를 낼 수 있음"],"shouldInclude":["새니타이저(ASan, UBSan)","초기화되지 않은 변수"],"commonMistakes":["정의되지 않은 동작은 항상 즉시 프로그램이 죽는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY97J9ZZY3X523R6Y0ME', 'CppLang', 'INTERMEDIATE', 'PRESET', '멀티스레드 환경에서 mutex, lock_guard, condition_variable을 설명하세요.', '{"mustInclude":["mutex로 임계 구역 보호","lock_guard/unique_lock은 RAII로 락을 관리","condition_variable은 조건이 만족될 때까지 대기·통지"],"shouldInclude":["spurious wakeup과 조건 검사 루프","교착 상태 방지(scoped_lock)"],"commonMistakes":["condition_variable의 wait를 mutex 락 없이 호출하거나 공유 조건을 락 없이 수정해도 된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY98BNFYYC0V2J9KD703', 'CppLang', 'INTERMEDIATE', 'PRESET', 'SFINAE와 concepts를 설명하세요.', '{"mustInclude":["템플릿 인자 치환 실패는 오류가 아니라 후보에서 제외되는 규칙(SFINAE)","enable_if로 조건부 오버로드 선택","C++20 concepts는 제약을 읽기 쉽게 표현하고 오류 메시지를 개선"],"shouldInclude":["requires 표현식","타입 특성(type_traits)"],"commonMistakes":["concepts가 런타임에 타입을 검사한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY998FNSV515JPPK1K2B', 'CppLang', 'INTERMEDIATE', 'PRESET', '컴파일러 최적화와 인라인 함수, ODR 위반을 설명하세요.', '{"mustInclude":["inline은 정의의 중복을 허용하는 링크 규칙이며 인라인 확장은 컴파일러 재량","ODR 위반은 여러 번역 단위의 정의가 다를 때 발생","-O2 등 최적화가 UB를 가정하고 동작"],"shouldInclude":["링크 타임 최적화(LTO)","헤더 온리 라이브러리"],"commonMistakes":["inline을 붙이면 항상 인라인 확장된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9ASNG3FD1VWH8JD7ZJ', 'CppLang', 'INTERMEDIATE', 'PRESET', '캐시 친화적인 코드를 작성하는 방법을 설명하세요.', '{"mustInclude":["연속된 메모리 접근으로 공간 지역성을 활용","구조체의 배열(AoS)과 배열의 구조체(SoA) 선택","false sharing 방지"],"shouldInclude":["vector와 list의 실제 성능","프로파일링"],"commonMistakes":["시간 복잡도가 같으면 실제 성능도 항상 같다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9B2MAFHRKQ22TTY1HH', 'CppLang', 'INTERMEDIATE', 'PRESET', 'C++11 이후의 현대적 C++에서 raw 포인터와 new를 피하는 이유를 설명하세요.', '{"mustInclude":["소유권이 코드에 드러나지 않아 누수와 이중 해제 위험","스마트 포인터와 컨테이너로 소유권 표현","예외 안전성을 위해 make_unique 사용"],"shouldInclude":["비소유 관찰 포인터는 raw 포인터 허용","string_view, span"],"commonMistakes":["raw 포인터를 쓰면 항상 메모리 누수가 발생한다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / Spring / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9CNJ772431B5W1ZQ3M', 'Spring', 'BEGINNER', 'PRESET', '스프링 프레임워크란 무엇이고 어떤 장점이 있나요?', '{"mustInclude":["자바 엔터프라이즈 개발을 돕는 오픈소스 프레임워크","IoC/DI로 객체 간 결합도를 낮춤","AOP, 트랜잭션, 웹 MVC 등 다양한 기능 제공"],"shouldInclude":["테스트 용이성","스프링 부트와의 관계"],"commonMistakes":["스프링이 웹 서버 자체라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9DS9GDHK34YVJSC3MH', 'Spring', 'BEGINNER', 'PRESET', 'IoC(제어의 역전)와 DI(의존성 주입)를 설명하세요.', '{"mustInclude":["객체 생성과 의존성 관리를 개발자가 아니라 컨테이너가 담당","의존성을 외부에서 주입받아 결합도를 낮춤","생성자·세터·필드 주입 방식"],"shouldInclude":["생성자 주입을 권장하는 이유","테스트 시 목 객체 주입"],"commonMistakes":["DI가 new 키워드를 사용하지 않는 것과 같다고만 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9EFQRT9XJTAF6W8Z0M', 'Spring', 'BEGINNER', 'PRESET', '스프링 빈(Bean)이란 무엇인가요?', '{"mustInclude":["스프링 컨테이너가 생성하고 관리하는 객체","@Component, @Service, @Bean 등으로 등록","기본 스코프는 싱글톤"],"shouldInclude":["컴포넌트 스캔","빈 이름과 타입으로 조회"],"commonMistakes":["new로 만든 객체도 자동으로 빈이 된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9F6T3NFKVGFBAY5GV1', 'Spring', 'BEGINNER', 'PRESET', '스프링 부트는 스프링과 무엇이 다른가요?', '{"mustInclude":["자동 설정(auto configuration)으로 설정을 최소화","스타터 의존성으로 라이브러리 구성을 단순화","내장 서버로 독립 실행 가능"],"shouldInclude":["application.yml 설정","Actuator"],"commonMistakes":["스프링 부트가 스프링과 별개의 프레임워크라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9GG92Q5CAASNH3BAAB', 'Spring', 'BEGINNER', 'PRESET', '@Controller와 @RestController의 차이를 설명하세요.', '{"mustInclude":["@Controller는 뷰 이름을 반환해 뷰 템플릿을 렌더링","@RestController는 @Controller와 @ResponseBody를 합친 것","반환값을 HTTP 본문(JSON)으로 직렬화"],"shouldInclude":["HttpMessageConverter","@RequestMapping 계열"],"commonMistakes":["@RestController가 항상 HTML 뷰를 반환한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9HBW17JJ9Y888TRGV1', 'Spring', 'BEGINNER', 'PRESET', '@Autowired는 어떻게 동작하나요?', '{"mustInclude":["컨테이너가 타입으로 알맞은 빈을 찾아 주입","같은 타입이 여러 개면 @Qualifier나 @Primary로 구분","생성자가 하나면 생략 가능"],"shouldInclude":["필수 여부 설정","순환 의존성 문제"],"commonMistakes":["@Autowired가 이름으로만 빈을 찾는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9J9JXC1NNMQG3PBNE8', 'Spring', 'BEGINNER', 'PRESET', '스프링 MVC의 요청 처리 흐름을 설명하세요.', '{"mustInclude":["DispatcherServlet이 요청을 받음","HandlerMapping으로 컨트롤러를 찾고 HandlerAdapter로 실행","결과를 뷰 리졸버나 메시지 컨버터로 응답"],"shouldInclude":["필터와 인터셉터","예외 처리 ControllerAdvice"],"commonMistakes":["컨트롤러가 직접 서블릿 컨테이너 요청을 받는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9K5VT32EB533KBJT8S', 'Spring', 'BEGINNER', 'PRESET', 'JPA와 Hibernate는 무엇이고 어떤 관계인가요?', '{"mustInclude":["JPA는 자바 ORM 표준 명세","Hibernate는 JPA의 대표 구현체","객체와 테이블을 매핑해 SQL을 직접 작성하는 양을 줄임"],"shouldInclude":["Spring Data JPA","영속성 컨텍스트"],"commonMistakes":["JPA가 구현체 없이 단독으로 동작한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9MGEEWB1ADT4D6043Q', 'Spring', 'BEGINNER', 'PRESET', '@Transactional은 무엇을 하나요?', '{"mustInclude":["메서드 실행을 하나의 트랜잭션으로 묶어 성공 시 커밋, 예외 시 롤백","프록시를 통해 동작","기본적으로 런타임 예외에서 롤백"],"shouldInclude":["readOnly 옵션","전파 속성"],"commonMistakes":["체크 예외도 기본적으로 롤백된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9NVT6V2XB3Z7VWX18J', 'Spring', 'BEGINNER', 'PRESET', '스프링 빈의 스코프(singleton, prototype)를 설명하세요.', '{"mustInclude":["singleton은 컨테이너당 하나의 인스턴스(기본값)","prototype은 요청할 때마다 새 인스턴스","웹 스코프(request, session)도 존재"],"shouldInclude":["싱글톤 빈의 상태 공유 주의","스코프 프록시"],"commonMistakes":["기본 스코프가 prototype이라고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / Spring / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9PV0S2SDR7N4PPZEVX', 'Spring', 'ELEMENTARY', 'PRESET', '스프링 AOP는 무엇이고 어떻게 동작하나요?', '{"mustInclude":["횡단 관심사(로깅, 트랜잭션, 보안)를 핵심 로직에서 분리","프록시를 만들어 메서드 호출을 가로챔","Advice, Pointcut, Aspect 개념"],"shouldInclude":["JDK 동적 프록시와 CGLIB","self-invocation 문제"],"commonMistakes":["AOP가 컴파일 시점에 코드를 항상 직접 수정한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9QQMCZT7D93XWMZ51K', 'Spring', 'ELEMENTARY', 'PRESET', '@Transactional이 같은 클래스 내부 호출에서 동작하지 않는 이유는 무엇인가요?', '{"mustInclude":["프록시를 거쳐야 트랜잭션 로직이 적용","this로 직접 호출하면 프록시를 우회","별도 빈으로 분리하거나 자기 자신 주입으로 해결"],"shouldInclude":["private 메서드에 적용 불가","AspectJ 모드"],"commonMistakes":["어노테이션만 붙이면 어떤 호출에서도 항상 동작한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9R8WCSA43A43H8YVD9', 'Spring', 'ELEMENTARY', 'PRESET', 'JPA의 영속성 컨텍스트와 엔티티의 생명주기를 설명하세요.', '{"mustInclude":["영속성 컨텍스트는 엔티티를 관리하는 1차 캐시 환경","비영속, 영속, 준영속, 삭제 상태","변경 감지(dirty checking)로 커밋 시 UPDATE 실행"],"shouldInclude":["flush 시점","동일성 보장"],"commonMistakes":["영속 상태 엔티티를 수정해도 save를 호출해야만 반영된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9SE7GCMMWWRBPNXBH9', 'Spring', 'ELEMENTARY', 'PRESET', 'JPA의 지연 로딩(LAZY)과 즉시 로딩(EAGER)을 설명하세요.', '{"mustInclude":["지연 로딩은 실제 사용 시점에 조회","즉시 로딩은 엔티티 조회 시 연관 엔티티도 함께 조회","실무에서는 지연 로딩을 기본으로 사용"],"shouldInclude":["프록시 객체","LazyInitializationException"],"commonMistakes":["즉시 로딩이 성능 문제 없이 항상 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9T7DZ3HGR67H5P8VHM', 'Spring', 'ELEMENTARY', 'PRESET', 'JPA의 N+1 문제와 해결 방법을 설명하세요.', '{"mustInclude":["연관 엔티티를 건건이 추가 조회하며(주로 지연 로딩) N번의 쿼리 발생","fetch join이나 @EntityGraph로 한 번에 조회","batch size 설정"],"shouldInclude":["페이징과 컬렉션 fetch join의 한계","DTO 조회"],"commonMistakes":["EAGER로 바꾸면 N+1이 항상 해결된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9V8VRSJPRNYB0NDXE1', 'Spring', 'ELEMENTARY', 'PRESET', '스프링 시큐리티의 인증과 인가 흐름을 설명하세요.', '{"mustInclude":["서블릿 필터 체인에서 인증 필터가 요청을 처리","인증 성공 시 SecurityContext에 Authentication 저장","인가는 권한에 따라 접근을 허용·거부"],"shouldInclude":["UserDetailsService","JWT 필터 추가"],"commonMistakes":["인증과 인가가 같은 개념이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9WZGK6SFQB3W99GKGV', 'Spring', 'ELEMENTARY', 'PRESET', '@Component, @Service, @Repository의 차이를 설명하세요.', '{"mustInclude":["모두 컴포넌트 스캔 대상으로 빈 등록","계층별 역할을 의미로 구분","@Repository는 데이터 접근 예외를 스프링 예외로 변환"],"shouldInclude":["스테레오타입 어노테이션","@Configuration과 @Bean"],"commonMistakes":["@Service에만 빈 등록 기능이 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9XT5YWW7S0DTXF1KXR', 'Spring', 'ELEMENTARY', 'PRESET', '스프링에서 예외를 전역으로 처리하는 방법을 설명하세요.', '{"mustInclude":["@RestControllerAdvice와 @ExceptionHandler 사용","예외별로 HTTP 상태와 응답 본문을 통일","컨트롤러마다 중복 처리를 제거"],"shouldInclude":["ResponseEntityExceptionHandler","에러 코드 설계"],"commonMistakes":["컨트롤러마다 try-catch를 쓰는 것이 권장된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9YGX5SF8SAMZJA4VX0', 'Spring', 'ELEMENTARY', 'PRESET', '검증(Validation)은 어떻게 수행하나요?', '{"mustInclude":["@Valid와 Bean Validation 어노테이션(@NotNull, @Size 등) 사용","검증 실패 시 MethodArgumentNotValidException 발생","메시지를 커스터마이징해 응답"],"shouldInclude":["그룹 검증","서비스 계층의 비즈니스 검증"],"commonMistakes":["검증은 프론트에서만 하면 충분하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KY9ZGK3QZQ9FM65EXFXD', 'Spring', 'ELEMENTARY', 'PRESET', '스프링 프로파일(Profile)과 외부 설정 관리를 설명하세요.', '{"mustInclude":["환경(local, prod)별로 설정과 빈을 분리","application-{profile}.yml로 설정 파일 분리","민감한 값은 환경 변수로 주입"],"shouldInclude":["@Value와 @ConfigurationProperties","설정 우선순위"],"commonMistakes":["비밀번호를 설정 파일에 직접 커밋해도 괜찮다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / Spring / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA0XE3967VJWHNT33RV', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링 빈의 생명주기와 BeanPostProcessor를 설명하세요.', '{"mustInclude":["생성, 의존성 주입, 초기화 콜백, 사용, 소멸 콜백 순서","@PostConstruct와 @PreDestroy","BeanPostProcessor로 빈 초기화 전후에 개입(프록시 생성)"],"shouldInclude":["InitializingBean","AOP 프록시가 만들어지는 시점"],"commonMistakes":["프로토타입 빈도 컨테이너가 소멸 콜백을 호출한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA1H3CQP21J28373WZG', 'Spring', 'INTERMEDIATE', 'PRESET', '트랜잭션 전파 옵션(REQUIRED, REQUIRES_NEW, NESTED)과 롤백 규칙을 설명하세요.', '{"mustInclude":["REQUIRED는 기존 트랜잭션에 참여하고 없으면 새로 시작","REQUIRES_NEW는 항상 새 트랜잭션을 시작","내부 예외가 외부에 영향을 주는 롤백 전용(rollback-only) 표시"],"shouldInclude":["NESTED와 세이브포인트","checked 예외 롤백 설정"],"commonMistakes":["REQUIRES_NEW 내부 트랜잭션의 롤백이 예외 전파와 무관하게 외부 트랜잭션을 자동으로 롤백시킨다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA2KB0Z8T287NDVH1VR', 'Spring', 'INTERMEDIATE', 'PRESET', 'JPA의 낙관적 락과 비관적 락, 동시성 문제 처리를 설명하세요.', '{"mustInclude":["낙관적 락은 @Version으로 충돌을 감지하고 재시도","비관적 락은 SELECT FOR UPDATE로 먼저 잠금","갱신 손실을 막는 방법과 데드락 고려"],"shouldInclude":["락 타임아웃","충돌 빈도에 따른 선택"],"commonMistakes":["JPA만 쓰면 동시 수정 문제가 자동으로 해결된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA3EWV45HT89HAJNKPY', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링 시큐리티의 필터 체인과 JWT 인증 구현 방법을 설명하세요.', '{"mustInclude":["커스텀 필터를 UsernamePasswordAuthenticationFilter 앞에 추가","토큰을 검증해 SecurityContext에 인증 정보를 설정","세션을 사용하지 않는 STATELESS 구성"],"shouldInclude":["AuthenticationEntryPoint와 AccessDeniedHandler","리프레시 토큰 전략"],"commonMistakes":["JWT를 쓰면 서버에 어떤 상태도 필요 없고 폐기도 쉽다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA42E4J55HKA5Y7DFCR', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링 부트의 자동 설정(Auto Configuration)은 어떻게 동작하나요?', '{"mustInclude":["@EnableAutoConfiguration이 classpath와 조건에 따라 설정 적용","@Conditional 계열 어노테이션으로 조건부 빈 등록","사용자가 정의한 빈이 있으면 자동 설정이 물러남"],"shouldInclude":["AutoConfiguration.imports 파일(Boot 2.7까지는 spring.factories)","자동 설정 디버깅(--debug)"],"commonMistakes":["자동 설정은 항상 모든 빈을 무조건 등록한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA53FXJQWSX22NV448H', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링에서 비동기 처리(@Async)와 이벤트(ApplicationEvent)를 설명하세요.', '{"mustInclude":["@Async는 별도 스레드 풀에서 메서드를 실행","이벤트로 결합도를 낮추고 @TransactionalEventListener로 커밋 후 처리","예외와 트랜잭션 컨텍스트 전파 주의"],"shouldInclude":["TaskExecutor 설정","비동기 실패 처리"],"commonMistakes":["@Async 메서드에서 호출자의 트랜잭션이 그대로 이어진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA6XF31S1ZA7M4PC66Y', 'Spring', 'INTERMEDIATE', 'PRESET', '커넥션 풀 크기와 트랜잭션 범위가 성능에 미치는 영향을 설명하세요.', '{"mustInclude":["트랜잭션 동안 커넥션을 점유","외부 API 호출 등 긴 작업을 트랜잭션 안에 두면 풀 고갈","풀 크기는 DB 처리량과 스레드 수를 고려해 설정"],"shouldInclude":["Open Session In View","읽기 전용 트랜잭션"],"commonMistakes":["커넥션 풀을 무조건 크게 하면 항상 성능이 좋아진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA78TG6GH6EYGH6GKYV', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링 캐시 추상화(@Cacheable)와 주의할 점을 설명하세요.', '{"mustInclude":["메서드 결과를 캐시해 같은 인자의 호출은 재사용","캐시 매니저로 Caffeine, Redis 등 구현을 교체","프록시 기반이라 내부 호출에는 적용되지 않음"],"shouldInclude":["@CacheEvict와 무효화 전략","TTL과 정합성"],"commonMistakes":["캐시는 데이터 정합성 문제를 일으키지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA83PVXN4B4QATZY53A', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링 테스트 전략(@SpringBootTest, @WebMvcTest, @DataJpaTest)을 설명하세요.', '{"mustInclude":["@SpringBootTest는 전체 컨텍스트를 로드","@WebMvcTest는 웹 계층만, @DataJpaTest는 JPA 계층만 로드","슬라이스 테스트로 속도를 높이고 목 객체를 활용"],"shouldInclude":["테스트 컨테이너로 실제 DB 검증","@Transactional 롤백의 한계"],"commonMistakes":["모든 테스트를 @SpringBootTest로 작성하는 것이 가장 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYA9DTFVN2CBZXY3YANS', 'Spring', 'INTERMEDIATE', 'PRESET', '스프링 WebFlux와 스프링 MVC의 차이와 선택 기준을 설명하세요.', '{"mustInclude":["MVC는 요청당 스레드 모델의 블로킹 방식","WebFlux는 논블로킹 이벤트 루프 기반의 리액티브 스트림","I/O 대기가 많고 동시 연결이 많을 때 유리하지만 블로킹 코드와 섞으면 이점이 사라짐"],"shouldInclude":["Mono와 Flux","러닝 커브와 디버깅"],"commonMistakes":["WebFlux가 항상 MVC보다 빠르다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / React / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAAHV8NSESQJR0MF74K', 'React', 'BEGINNER', 'PRESET', 'React란 무엇이고 어떤 특징이 있나요?', '{"mustInclude":["UI를 만들기 위한 자바스크립트 라이브러리","컴포넌트 기반으로 UI를 구성","선언형 방식으로 상태에 따라 화면을 그림"],"shouldInclude":["단방향 데이터 흐름","가상 DOM"],"commonMistakes":["React가 완전한 프레임워크라서 라우팅과 상태 관리를 모두 내장한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYABTXWD2K7TPBWX6TZZ', 'React', 'BEGINNER', 'PRESET', 'JSX란 무엇인가요?', '{"mustInclude":["자바스크립트 안에서 HTML과 비슷한 문법으로 UI를 표현하는 확장 문법","Babel/SWC 등이 React.createElement(또는 jsx 런타임 함수) 호출로 변환","중괄호로 자바스크립트 표현식 삽입"],"shouldInclude":["class 대신 className","하나의 루트 요소 규칙(프래그먼트)"],"commonMistakes":["JSX가 브라우저에서 그대로 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAC02X08K324TEEGEHP', 'React', 'BEGINNER', 'PRESET', 'props와 state의 차이를 설명하세요.', '{"mustInclude":["props는 부모가 자식에게 전달하는 읽기 전용 데이터","state는 컴포넌트가 가지는 변경 가능한 내부 상태","state가 바뀌면 리렌더링"],"shouldInclude":["props 직접 수정 금지","상태 끌어올리기"],"commonMistakes":["자식 컴포넌트가 props를 직접 수정해도 된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYADTPGC0RFMSVEYCAQA', 'React', 'BEGINNER', 'PRESET', '함수형 컴포넌트와 클래스형 컴포넌트의 차이를 설명하세요.', '{"mustInclude":["함수형은 Hooks로 상태와 생명주기를 다룸","클래스형은 this.state와 생명주기 메서드 사용","현재는 함수형 컴포넌트가 권장"],"shouldInclude":["this 바인딩 문제 제거","코드 재사용(커스텀 훅)"],"commonMistakes":["함수형 컴포넌트는 상태를 가질 수 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAEGM6R3FC27JZDBQW8', 'React', 'BEGINNER', 'PRESET', 'useState는 어떻게 동작하나요?', '{"mustInclude":["상태 값과 변경 함수를 배열로 반환","setState 호출 시 리렌더링","이전 값을 기반으로 갱신할 때는 함수형 업데이트 사용"],"shouldInclude":["상태는 불변하게 갱신","비동기적 배치 처리"],"commonMistakes":["상태 변수를 직접 수정해도 화면이 갱신된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAFPXK2HJKJ6A9AQJC6', 'React', 'BEGINNER', 'PRESET', 'useEffect는 무엇이고 의존성 배열의 역할은 무엇인가요?', '{"mustInclude":["렌더링 후 부수 효과(데이터 요청, 구독 등)를 실행","의존성 배열의 값이 바뀔 때만 다시 실행","빈 배열이면 의존성 변경으로 다시 실행되지 않고 마운트 시 실행(개발 환경의 Strict Mode에서는 setup과 cleanup이 한 번 더 실행될 수 있음)"],"shouldInclude":["클린업 함수","의존성 누락 문제"],"commonMistakes":["useEffect가 렌더링 전에 동기적으로 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAGEPTCKQJX334EP21Y', 'React', 'BEGINNER', 'PRESET', '리스트를 렌더링할 때 key를 왜 사용하나요?', '{"mustInclude":["React가 어떤 항목이 바뀌었는지 식별","안정적이고 고유한 값을 사용","배열 인덱스는 순서가 바뀌면 문제"],"shouldInclude":["재조정(reconciliation)","key의 범위는 형제 사이"],"commonMistakes":["key가 컴포넌트의 props로 전달된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAH85MR5GJ4XATDM35P', 'React', 'BEGINNER', 'PRESET', '조건부 렌더링과 이벤트 처리를 설명하세요.', '{"mustInclude":["삼항 연산자나 && 로 조건에 따라 렌더링","이벤트 핸들러는 camelCase로 함수를 전달","이벤트 핸들러를 호출 결과가 아니라 함수로 전달"],"shouldInclude":["합성 이벤트","preventDefault"],"commonMistakes":["onClick={handle()} 처럼 쓰면 클릭 시 호출된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAJMFEXVZF8FP1PJGF9', 'React', 'BEGINNER', 'PRESET', '가상 DOM(Virtual DOM)이란 무엇인가요?', '{"mustInclude":["실제 DOM의 가벼운 자바스크립트 표현","상태 변경 시 새 가상 DOM과 이전 것을 비교(diff)","변경된 부분만 실제 DOM에 반영"],"shouldInclude":["재조정 알고리즘","항상 더 빠른 것은 아님"],"commonMistakes":["가상 DOM을 쓰면 실제 DOM 조작이 전혀 일어나지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAKQN67P85RYDVVJAXZ', 'React', 'BEGINNER', 'PRESET', '컴포넌트 간 데이터를 전달하는 방법을 설명하세요.', '{"mustInclude":["부모에서 자식으로는 props","자식에서 부모로는 콜백 함수를 props로 전달","멀리 떨어진 컴포넌트는 Context나 상태 관리 라이브러리"],"shouldInclude":["상태 끌어올리기","props drilling 문제"],"commonMistakes":["자식이 부모의 상태를 직접 수정할 수 있다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / React / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAMW8RWGWBETVBM7DAN', 'React', 'ELEMENTARY', 'PRESET', '리렌더링은 언제 발생하고 어떻게 줄이나요?', '{"mustInclude":["상태나 props가 바뀌거나 부모가 렌더링될 때 발생","React.memo, useMemo, useCallback으로 불필요한 렌더링 방지","상태를 필요한 컴포넌트 가까이에 두기"],"shouldInclude":["참조 동일성","과도한 메모이제이션의 비용"],"commonMistakes":["state가 바뀌지 않아도 리렌더링이 절대 발생하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYANC9BH313EEA8V7SXT', 'React', 'ELEMENTARY', 'PRESET', 'useMemo와 useCallback의 차이를 설명하세요.', '{"mustInclude":["useMemo는 계산 결과 값을 메모이제이션","useCallback은 함수 자체를 메모이제이션","의존성 배열이 바뀔 때만 다시 계산·생성"],"shouldInclude":["React.memo와의 조합","남용 시 오히려 비용 증가"],"commonMistakes":["항상 사용하면 성능이 반드시 좋아진다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAP9ZAM9HE4MWBH65DH', 'React', 'ELEMENTARY', 'PRESET', 'useRef는 무엇이고 언제 사용하나요?', '{"mustInclude":["렌더링 사이에 값을 유지하는 변경 가능한 객체","값이 바뀌어도 리렌더링을 일으키지 않음","DOM 요소 접근과 이전 값 저장에 사용"],"shouldInclude":["타이머 ID 저장","state와의 차이"],"commonMistakes":["ref 값이 바뀌면 컴포넌트가 리렌더링된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAQKGT2MM93VGJDT1F5', 'React', 'ELEMENTARY', 'PRESET', 'Context API는 무엇이고 단점은 무엇인가요?', '{"mustInclude":["props drilling 없이 트리 전체에 값을 전달","Provider와 useContext 사용","값이 바뀌면 구독한 모든 컴포넌트가 리렌더링"],"shouldInclude":["Context 분리","상태 관리 라이브러리와의 비교"],"commonMistakes":["Context가 모든 전역 상태 문제를 성능 걱정 없이 해결한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYARYC62EYXEJJJXZ3SV', 'React', 'ELEMENTARY', 'PRESET', '제어 컴포넌트와 비제어 컴포넌트의 차이를 설명하세요.', '{"mustInclude":["제어 컴포넌트는 입력 값을 React state가 관리","비제어 컴포넌트는 DOM이 값을 관리하고 ref로 읽음","폼 검증과 실시간 반응에는 제어 컴포넌트가 유리"],"shouldInclude":["value와 onChange","defaultValue"],"commonMistakes":["제어 컴포넌트는 onChange 없이도 입력할 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYASYMPTGN387KJGY29W', 'React', 'ELEMENTARY', 'PRESET', '커스텀 훅을 만드는 이유와 규칙을 설명하세요.', '{"mustInclude":["상태 로직을 컴포넌트 간에 재사용","이름이 use로 시작","훅은 최상위에서만 호출하고 조건문·반복문 안에서 호출하지 않음"],"shouldInclude":["훅 호출 순서가 보장되어야 하는 이유","데이터 페칭 훅 예"],"commonMistakes":["커스텀 훅은 컴포넌트 UI를 반환해야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYATW8X407XC94KJV1NZ', 'React', 'ELEMENTARY', 'PRESET', 'React 컴포넌트의 생명주기를 Hooks와 연결해 설명하세요.', '{"mustInclude":["마운트, 업데이트, 언마운트 단계","useEffect로 마운트·업데이트·정리를 표현","클린업 함수가 언마운트와 재실행 전에 호출"],"shouldInclude":["Strict Mode의 이중 실행","클래스 생명주기 메서드와의 대응"],"commonMistakes":["useEffect가 언마운트에서만 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAVP7SY74Z5ZM44GQ94', 'React', 'ELEMENTARY', 'PRESET', 'React Router의 기본 개념을 설명하세요.', '{"mustInclude":["클라이언트 사이드 라우팅으로 페이지 전환 시 새로고침 없음","Route로 경로와 컴포넌트를 매핑","Link, useNavigate, useParams 사용"],"shouldInclude":["중첩 라우트","인증이 필요한 라우트 보호"],"commonMistakes":["Link가 서버에 매번 전체 페이지를 요청한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAWJ12992C8ZG57VMCG', 'React', 'ELEMENTARY', 'PRESET', '상태 관리 라이브러리(Redux, Zustand, Recoil)를 왜 사용하나요?', '{"mustInclude":["여러 컴포넌트가 공유하는 상태를 한곳에서 관리","상태 변경 흐름을 예측 가능하게 함","props drilling 감소"],"shouldInclude":["서버 상태와 클라이언트 상태의 구분(React Query)","필요하지 않은 경우에는 쓰지 않기"],"commonMistakes":["모든 상태를 전역 스토어에 두는 것이 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAXCEN69R3T4T6SYKZG', 'React', 'ELEMENTARY', 'PRESET', 'React에서 API 데이터를 불러오는 일반적인 패턴을 설명하세요.', '{"mustInclude":["useEffect 안에서 fetch로 요청하고 상태에 저장","로딩과 에러 상태를 함께 관리","컴포넌트가 사라지면 요청을 취소하거나 무시"],"shouldInclude":["경쟁 상태(race condition) 방지","React Query 같은 라이브러리"],"commonMistakes":["useEffect 콜백 자체를 async 함수로 만들어도 문제가 없다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / React / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAYG2R5XZ2H3CQPMNVA', 'React', 'INTERMEDIATE', 'PRESET', 'React의 재조정(Reconciliation) 알고리즘과 Fiber를 설명하세요.', '{"mustInclude":["트리를 비교할 때 같은 타입·같은 위치의 요소만 갱신하고 key로 리스트를 식별","Fiber는 작업을 작은 단위로 나누어 중단·재개가 가능한 구조","우선순위에 따라 렌더링 작업을 스케줄링"],"shouldInclude":["O(n) 휴리스틱","동시성 렌더링"],"commonMistakes":["React가 매번 트리 전체를 O(n^3)로 비교한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYAZ00AMP96HSD46MDQ2', 'React', 'INTERMEDIATE', 'PRESET', 'useEffect의 의존성 배열 문제(stale closure)와 해결 방법을 설명하세요.', '{"mustInclude":["렌더링 시점의 값을 클로저가 캡처해 오래된 값을 참조","의존성 배열에 사용하는 값을 모두 포함","함수형 업데이트나 ref, useReducer로 해결"],"shouldInclude":["eslint-plugin-react-hooks","useEffectEvent"],"commonMistakes":["의존성 배열을 비워 두면 항상 최신 값을 읽는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB0PNJBWKRV2Y8P14NE', 'React', 'INTERMEDIATE', 'PRESET', 'React 18의 동시성 기능(Suspense, startTransition, useDeferredValue)을 설명하세요.', '{"mustInclude":["긴급하지 않은 업데이트를 낮은 우선순위로 처리해 UI 응답성 유지","Suspense로 비동기 UI의 로딩 상태 선언","startTransition/useDeferredValue로 업데이트를 낮은 우선순위(transition)로 표시"],"shouldInclude":["transition 상태","서버 컴포넌트와의 관계","자동 배칭"],"commonMistakes":["동시성 렌더링이 자바스크립트를 멀티스레드로 실행한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB17R0T37DYMNHW6455', 'React', 'INTERMEDIATE', 'PRESET', '서버 사이드 렌더링(SSR), 정적 생성(SSG), 클라이언트 사이드 렌더링(CSR)을 비교하세요.', '{"mustInclude":["CSR은 브라우저에서 렌더링해 초기 로딩이 느리고 SEO에 불리","SSR은 요청마다 서버에서 HTML 생성","SSG는 빌드 시 미리 HTML 생성하고 하이드레이션으로 상호작용"],"shouldInclude":["하이드레이션 불일치","Next.js 렌더링 전략"],"commonMistakes":["SSR이면 하이드레이션이 필요 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB281KQHJQEQZ7HBRMW', 'React', 'INTERMEDIATE', 'PRESET', 'React에서 성능 문제를 진단하고 개선하는 과정을 설명하세요.', '{"mustInclude":["React DevTools Profiler로 렌더링 횟수와 시간을 측정","불필요한 상태 위치와 컴포넌트 분할 개선","가상화(windowing), 코드 스플리팅, 메모이제이션 적용"],"shouldInclude":["key 사용과 상태 구조","번들 크기 분석"],"commonMistakes":["측정 없이 모든 컴포넌트에 React.memo를 붙이는 것이 최적이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB3AJCT6E18E4BCJA1S', 'React', 'INTERMEDIATE', 'PRESET', 'React의 상태 설계 원칙(파생 상태, 상태 끌어올리기, 정규화)을 설명하세요.', '{"mustInclude":["계산할 수 있는 값은 상태로 두지 않고 렌더링 중 계산","공유 상태는 가장 가까운 공통 부모로 끌어올림","중복된 상태를 피해 단일 진실 공급원 유지"],"shouldInclude":["useReducer","서버 상태 캐시","중첩·중복 데이터를 id 기준으로 평탄화(정규화)"],"commonMistakes":["props로 받은 값을 state에 복사해 두는 것이 항상 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB40PFHSWCGFGYZY29X', 'React', 'INTERMEDIATE', 'PRESET', 'React Query(TanStack Query) 같은 서버 상태 관리 도구가 해결하는 문제를 설명하세요.', '{"mustInclude":["캐싱, 재검증, 중복 요청 제거","로딩·에러 상태와 재시도 관리","서버 상태와 클라이언트 상태의 분리"],"shouldInclude":["staleTime과 gcTime(v4까지는 cacheTime)","낙관적 업데이트"],"commonMistakes":["서버 데이터를 Redux 같은 전역 상태에 그대로 복제하는 것이 가장 좋다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB5Y477Y53HKCQ9X6V8', 'React', 'INTERMEDIATE', 'PRESET', 'React 앱의 보안 이슈(XSS, 토큰 저장)와 대응 방법을 설명하세요.', '{"mustInclude":["React는 기본적으로 출력 값을 이스케이프하지만 dangerouslySetInnerHTML은 위험","토큰을 localStorage에 두면 XSS에 노출","HttpOnly 쿠키, CSP, 입력 검증"],"shouldInclude":["서드파티 스크립트 위험","의존성 취약점 점검"],"commonMistakes":["React를 쓰면 XSS를 신경 쓸 필요가 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB6YXKNS5K68VZENVF1', 'React', 'INTERMEDIATE', 'PRESET', '컴포넌트 설계에서 합성(composition)과 상속을 비교하세요.', '{"mustInclude":["React는 상속보다 합성을 권장","children과 props로 유연하게 구성","컨테이너·프레젠테이션 분리와 렌더 프롭, 커스텀 훅으로 로직 재사용"],"shouldInclude":["고차 컴포넌트(HOC)","컴파운드 컴포넌트 패턴"],"commonMistakes":["컴포넌트 재사용에는 상속이 필수라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB76V70XC6DF0SBHA63', 'React', 'INTERMEDIATE', 'PRESET', 'React에서 에러 경계(Error Boundary)와 비동기 오류 처리를 설명하세요.', '{"mustInclude":["에러 경계는 렌더링 중 발생한 오류를 잡아 대체 UI를 표시","클래스 컴포넌트(getDerivedStateFromError)로 구현","이벤트 핸들러와 비동기 코드의 오류는 잡지 못해 직접 처리"],"shouldInclude":["react-error-boundary","로깅과 복구"],"commonMistakes":["에러 경계가 이벤트 핸들러의 오류도 모두 잡는다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / NodeJS / 입문(BEGINNER)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB84B9S9GKM7HRP0DYS', 'NodeJS', 'BEGINNER', 'PRESET', 'Node.js란 무엇인가요?', '{"mustInclude":["V8 엔진 기반의 자바스크립트 런타임","브라우저 밖(서버)에서 자바스크립트를 실행","비동기 논블로킹 I/O 모델"],"shouldInclude":["npm 생태계","싱글 스레드 이벤트 루프"],"commonMistakes":["Node.js가 자바스크립트 프레임워크라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYB9RD7K21CNS61DYAV8', 'NodeJS', 'BEGINNER', 'PRESET', 'Node.js가 싱글 스레드인데 어떻게 많은 요청을 처리하나요?', '{"mustInclude":["이벤트 루프가 비동기 I/O 완료 시점에 콜백을 실행","I/O는 OS와 libuv 스레드 풀에 위임","요청마다 스레드를 만들지 않음"],"shouldInclude":["CPU 집약 작업의 한계","libuv"],"commonMistakes":["Node.js가 내부적으로 어떤 스레드도 사용하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBA5FVWT75GMPRRK9Y0', 'NodeJS', 'BEGINNER', 'PRESET', 'npm과 package.json은 무엇인가요?', '{"mustInclude":["npm은 패키지 관리자","package.json은 프로젝트 메타데이터와 의존성 정의","dependencies와 devDependencies 구분"],"shouldInclude":["package-lock.json","scripts 필드"],"commonMistakes":["node_modules를 저장소에 반드시 커밋해야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBB4VBQ0AM84E1GCGY3', 'NodeJS', 'BEGINNER', 'PRESET', 'CommonJS와 ES 모듈 방식의 차이를 설명하세요.', '{"mustInclude":["CommonJS는 require와 module.exports","ES 모듈은 import/export이며 정적 분석 가능","Node에서 package.json의 type 필드로 선택"],"shouldInclude":["확장자 .mjs/.cjs","동적 import"],"commonMistakes":["두 방식을 한 파일에서 아무 제약 없이 섞어 쓸 수 있다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBC73938RW7V8HSZRZA', 'NodeJS', 'BEGINNER', 'PRESET', '콜백, Promise, async/await의 차이를 설명하세요.', '{"mustInclude":["콜백은 비동기 완료 시 호출되는 함수이며 중첩되면 콜백 지옥","Promise는 체이닝으로 비동기 흐름을 표현","async/await는 Promise를 동기 코드처럼 작성"],"shouldInclude":["에러 우선 콜백 규약","util.promisify"],"commonMistakes":["async 함수가 값을 직접 반환하고 Promise를 만들지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBDEPV2ZRFBA2KDD21F', 'NodeJS', 'BEGINNER', 'PRESET', 'Express란 무엇이고 미들웨어는 무엇인가요?', '{"mustInclude":["Node.js의 웹 프레임워크","미들웨어는 요청과 응답 사이에서 실행되는 함수(req, res, next)","등록 순서대로 실행"],"shouldInclude":["라우팅","에러 처리 미들웨어"],"commonMistakes":["미들웨어는 등록 순서와 관계없이 실행된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBERGT5DQE4H68AQXEW', 'NodeJS', 'BEGINNER', 'PRESET', 'process.env와 환경 변수는 왜 사용하나요?', '{"mustInclude":["설정과 비밀 값을 코드와 분리","환경(개발, 운영)별로 다른 값 사용","dotenv로 로컬 개발 시 .env 파일 로드"],"shouldInclude":[".env를 저장소에 올리지 않기","설정 검증"],"commonMistakes":["API 키를 소스 코드에 직접 작성하는 것이 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBFZW43R9DKR4KMNXEG', 'NodeJS', 'BEGINNER', 'PRESET', 'fs 모듈로 파일을 읽을 때 동기와 비동기 방식의 차이를 설명하세요.', '{"mustInclude":["동기 방식(readFileSync)은 완료될 때까지 이벤트 루프를 막음","비동기 방식은 콜백이나 Promise로 결과를 받음","서버에서는 비동기 방식을 선호"],"shouldInclude":["스트림","fs/promises"],"commonMistakes":["동기 파일 읽기가 서버 요청 처리 중에 사용해도 문제가 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBG9CDZVBJJ3MBDS4AG', 'NodeJS', 'BEGINNER', 'PRESET', 'REST API의 라우팅과 요청 본문 파싱을 Express에서 어떻게 구현하나요?', '{"mustInclude":["app.get, app.post 등으로 경로와 메서드를 처리","express.json() 미들웨어로 JSON 본문 파싱","req.params, req.query, req.body 사용"],"shouldInclude":["라우터 분리","상태 코드와 응답 형식"],"commonMistakes":["express.json() 없이도 req.body에 항상 파싱된 값이 들어온다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBH92JWXXQT0RPPNPJ2', 'NodeJS', 'BEGINNER', 'PRESET', 'Node.js에서 에러 처리를 어떻게 하나요?', '{"mustInclude":["동기 코드는 try-catch","비동기 코드는 Promise의 catch나 async 함수의 try-catch","처리되지 않은 예외는 프로세스를 종료시킬 수 있음"],"shouldInclude":["Express 에러 미들웨어","unhandledRejection"],"commonMistakes":["try-catch만 쓰면 콜백 안의 비동기 에러도 항상 잡힌다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / NodeJS / 초급(ELEMENTARY)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBJA2Y1HE74QJ9ZJDM3', 'NodeJS', 'ELEMENTARY', 'PRESET', 'Node.js 이벤트 루프의 단계(timers, poll, check 등)를 설명하세요.', '{"mustInclude":["timers 단계는 setTimeout 콜백 실행","poll 단계는 I/O 이벤트 처리","check 단계는 setImmediate 콜백 실행"],"shouldInclude":["process.nextTick과 마이크로태스크","단계 사이의 순서"],"commonMistakes":["setTimeout과 setImmediate의 순서가 항상 고정이라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBKG7TXH3SKGT0NXJAW', 'NodeJS', 'ELEMENTARY', 'PRESET', '스트림(Stream)과 버퍼(Buffer)는 무엇인가요?', '{"mustInclude":["버퍼는 이진 데이터를 담는 메모리 영역","스트림은 데이터를 조각 단위로 처리해 메모리를 절약","Readable, Writable, Duplex, Transform 종류"],"shouldInclude":["pipe와 백프레셔","큰 파일 처리"],"commonMistakes":["스트림이 전체 데이터를 먼저 메모리에 올린다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBMRF9SQ1JFW91YQ7JD', 'NodeJS', 'ELEMENTARY', 'PRESET', 'Express 미들웨어 체인과 에러 처리 미들웨어를 설명하세요.', '{"mustInclude":["next()로 다음 미들웨어에 제어를 넘김","인자가 네 개(err, req, res, next)인 함수가 에러 미들웨어","next(err)로 에러를 전달"],"shouldInclude":["비동기 라우트의 에러 전달","응답 후 next 호출 주의"],"commonMistakes":["에러 미들웨어는 라우트보다 앞에 등록해야 한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBN88XAHP0WCAF53D4G', 'NodeJS', 'ELEMENTARY', 'PRESET', 'Node.js에서 JWT 인증을 구현하는 흐름을 설명하세요.', '{"mustInclude":["로그인 시 서명된 토큰 발급","요청 헤더의 토큰을 미들웨어에서 검증","검증 성공 시 사용자 정보를 req에 담아 다음 단계로 전달"],"shouldInclude":["액세스·리프레시 토큰 분리","비밀 키 관리"],"commonMistakes":["JWT의 payload가 암호화되어 있어 민감한 정보를 담아도 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBPWE3BCFVB5ZX5E8G5', 'NodeJS', 'ELEMENTARY', 'PRESET', '비밀번호를 안전하게 저장하는 방법을 설명하세요.', '{"mustInclude":["평문이 아니라 bcrypt 같은 느린 해시 함수로 해시","솔트를 사용해 같은 비밀번호도 다른 해시","해시를 복호화할 수는 없고 비교만 가능"],"shouldInclude":["argon2","비용 계수(cost)"],"commonMistakes":["MD5나 SHA-1 한 번 해시하면 충분하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBQHA0DHFWTCZ5Q37R0', 'NodeJS', 'ELEMENTARY', 'PRESET', 'Node.js에서 데이터베이스 연결과 커넥션 풀을 어떻게 사용하나요?', '{"mustInclude":["요청마다 새 연결을 만들지 않고 풀에서 재사용","풀 크기를 설정해 동시 연결 수를 제한","파라미터 바인딩으로 SQL 인젝션 방지"],"shouldInclude":["트랜잭션 처리","연결 해제와 종료 처리","ORM(Prisma, TypeORM, Sequelize)이나 쿼리 빌더 사용"],"commonMistakes":["문자열 연결로 SQL을 만들어도 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBRS9EFBVSRZVBFPBRK', 'NodeJS', 'ELEMENTARY', 'PRESET', 'CORS 설정을 Express에서 어떻게 하나요?', '{"mustInclude":["cors 미들웨어로 허용 출처와 메서드를 지정","쿠키를 쓰면 credentials 옵션과 정확한 origin 필요","프리플라이트(OPTIONS) 요청 처리"],"shouldInclude":["허용 목록(allowlist)","와일드카드 사용 위험"],"commonMistakes":["운영 환경에서도 모든 출처를 허용하는 것이 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBSAD3C7R7AVN72NV9V', 'NodeJS', 'ELEMENTARY', 'PRESET', '테스트(Jest, Supertest)를 Node.js API에 어떻게 적용하나요?', '{"mustInclude":["Jest로 단위 테스트와 목 객체 작성","Supertest로 HTTP 엔드포인트를 통합 테스트","외부 의존성은 목으로 대체하거나 테스트 DB 사용"],"shouldInclude":["테스트 격리","커버리지"],"commonMistakes":["테스트가 운영 DB를 직접 사용해도 괜찮다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBTRP92QGFK7QCXY8FR', 'NodeJS', 'ELEMENTARY', 'PRESET', '프로세스 관리자(PM2)와 클러스터 모듈을 설명하세요.', '{"mustInclude":["클러스터는 보통 CPU 코어 수만큼 워커 프로세스를 fork해 같은 포트를 공유","PM2는 프로세스 재시작과 모니터링, 로드 밸런싱 제공","프로세스 간 메모리는 공유되지 않음"],"shouldInclude":["무중단 재시작","컨테이너 환경에서의 대안"],"commonMistakes":["워커 프로세스끼리 메모리 변수를 공유한다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBVN8XD24WKAC8696CK', 'NodeJS', 'ELEMENTARY', 'PRESET', '에러 우선 콜백과 EventEmitter를 설명하세요.', '{"mustInclude":["에러 우선 콜백은 첫 인자로 에러를 전달하는 규약","EventEmitter는 이벤트를 발행(emit)하고 구독(on)","스트림과 HTTP 서버가 EventEmitter 기반"],"shouldInclude":["once와 removeListener","error 이벤트 처리"],"commonMistakes":["EventEmitter의 이벤트 처리가 항상 비동기로 실행된다고 설명"]}', NOW());

-- ============================================================
-- 프레임워크 / NodeJS / 중급(INTERMEDIATE)
-- ============================================================
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBW3YR0N200QJM7Y2G3', 'NodeJS', 'INTERMEDIATE', 'PRESET', '이벤트 루프를 막지 않으려면 CPU 집약 작업을 어떻게 처리해야 하나요?', '{"mustInclude":["워커 스레드(worker_threads)로 별도 스레드에서 처리","자식 프로세스나 별도 서비스·큐로 분리","작업을 잘게 나눠 setImmediate로 양보"],"shouldInclude":["클러스터와의 차이","작업 큐(Bull 등)"],"commonMistakes":["async/await로 감싸면 CPU 작업도 이벤트 루프를 막지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBXZ5HDJZY4JCMKMMWW', 'NodeJS', 'INTERMEDIATE', 'PRESET', '스트림의 백프레셔(backpressure)는 무엇이고 어떻게 다루나요?', '{"mustInclude":["쓰는 속도가 소비 속도보다 빨라 메모리가 쌓이는 문제","write()가 false를 반환하면 drain 이벤트까지 기다림","pipe/pipeline이 백프레셔를 자동 처리"],"shouldInclude":["highWaterMark","stream.pipeline의 에러 처리"],"commonMistakes":["백프레셔는 스트림에서 신경 쓸 필요가 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBYB1VXAWG42T8KQS3B', 'NodeJS', 'INTERMEDIATE', 'PRESET', 'Node.js의 메모리 누수 원인과 진단 방법을 설명하세요.', '{"mustInclude":["전역 변수, 클로저, 해제되지 않은 이벤트 리스너와 타이머","무한히 커지는 캐시","힙 스냅샷과 --inspect, 프로파일러로 진단"],"shouldInclude":["--max-old-space-size","WeakMap/WeakRef"],"commonMistakes":["Node.js는 GC가 있어 메모리 누수가 발생하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYBZHD0AERKWM02ZETY5', 'NodeJS', 'INTERMEDIATE', 'PRESET', 'Express 앱의 보안 모범 사례를 설명하세요.', '{"mustInclude":["helmet으로 보안 헤더 설정","입력 검증과 SQL·NoSQL 인젝션 방지","레이트 리밋, HTTPS, 의존성 취약점 점검"],"shouldInclude":["쿠키 보안 옵션","에러 메시지에 내부 정보 노출 금지"],"commonMistakes":["프론트엔드에서 검증했으므로 서버 검증은 생략해도 된다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYC0GDPS299987QA64T0', 'NodeJS', 'INTERMEDIATE', 'PRESET', '애플리케이션 서버를 여러 대로 확장할 때 Node.js에서 고려할 점을 설명하세요.', '{"mustInclude":["서버를 무상태(stateless)로 설계","세션과 캐시는 Redis 같은 외부 저장소 사용","로드 밸런서와 헬스 체크, 그레이스풀 셧다운"],"shouldInclude":["스티키 세션","웹소켓 확장 시 Pub/Sub"],"commonMistakes":["서버 메모리에 세션을 저장해도 서버를 늘리는 데 문제가 없다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYC1JP67V8REBZPTNSSB', 'NodeJS', 'INTERMEDIATE', 'PRESET', '그레이스풀 셧다운(graceful shutdown)을 어떻게 구현하나요?', '{"mustInclude":["SIGTERM 신호를 받아 새 연결 수락을 중지","진행 중인 요청을 마무리한 뒤 DB 연결 등 자원 정리","제한 시간이 지나면 강제 종료"],"shouldInclude":["server.close","쿠버네티스의 종료 흐름"],"commonMistakes":["SIGTERM을 받으면 즉시 process.exit()를 호출하는 것이 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYC2VYTAHV8X2WBQJPHY', 'NodeJS', 'INTERMEDIATE', 'PRESET', 'Node.js에서 비동기 오류가 프로세스를 죽이는 경우와 대응을 설명하세요.', '{"mustInclude":["처리되지 않은 Promise rejection과 uncaughtException","최상위에서 로깅 후 안전하게 종료하고 프로세스 매니저가 재시작","async 라우트의 에러를 next로 전달하거나 래퍼 사용"],"shouldInclude":["unhandledRejection 기본 동작","에러 모니터링"],"commonMistakes":["uncaughtException을 잡고 계속 서비스하는 것이 안전하다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYC3SZ61YY1NV7FW5K7Q', 'NodeJS', 'INTERMEDIATE', 'PRESET', 'NestJS 같은 프레임워크와 Express를 비교하세요.', '{"mustInclude":["Express는 최소한의 구조를 제공하는 미니멀 프레임워크","NestJS는 모듈·DI·데코레이터 기반의 구조화된 프레임워크","규모가 커질수록 구조와 테스트 용이성이 이점"],"shouldInclude":["타입스크립트 친화성","Fastify 어댑터"],"commonMistakes":["NestJS가 Express와 전혀 관계없는 독립 서버라고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYC4YVZM1BTYHSXXB5EP', 'NodeJS', 'INTERMEDIATE', 'PRESET', '데이터베이스 트랜잭션과 동시성 문제를 Node.js 애플리케이션에서 어떻게 다루나요?', '{"mustInclude":["트랜잭션 안에서 같은 커넥션을 사용","경쟁 상태를 낙관적·비관적 락이나 유니크 제약으로 방지","외부 호출을 트랜잭션 밖으로 분리"],"shouldInclude":["재시도와 멱등성","격리 수준 선택"],"commonMistakes":["싱글 스레드라서 동시성 문제가 발생하지 않는다고 설명"]}', NOW());
INSERT INTO questions (id, concept_tag, difficulty, source, content, evaluation_criteria, created_at)
VALUES ('01M8J9KYC5FVWBB0C4WX89QAFN', 'NodeJS', 'INTERMEDIATE', 'PRESET', '로깅과 모니터링(구조화 로그, 메트릭, 트레이싱)을 어떻게 구성하나요?', '{"mustInclude":["JSON 구조화 로그와 요청 ID 상관관계","메트릭(지연, 오류율)과 알림","분산 트레이싱으로 병목 파악"],"shouldInclude":["민감 정보 마스킹","로그 레벨 관리"],"commonMistakes":["console.log만으로 운영 환경 모니터링이 충분하다고 설명"]}', NOW());
