-- V5로 적재한 시드 질문의 채점 기준 보정 (V5는 이미 적용되어 수정할 수 없으므로 UPDATE로 고친다)
-- 대상은 V5가 정한 고정 ID로 식별한다. 해당 질문이 없는 환경에서는 아무 행도 바뀌지 않는다
-- 이후에도 질문을 고치거나 추가할 때는 이 파일을 수정하지 말고 V7 이후 마이그레이션을 새로 만든다

-- Python / ELEMENTARY: 클래스의 인스턴스 메서드, 클래스 메서드, 정적 메서드를 비교하세요.
-- commonMistakes가 "정적 메서드가 인스턴스 상태에 접근할 수 있다"였으나, 인스턴스를 인자로 명시적으로 받으면 사실이다.
-- 정적 메서드에 self가 자동으로 제공된다는 설명만 오답으로 좁힌다
UPDATE questions
SET evaluation_criteria = '{"mustInclude":["인스턴스 메서드는 첫 인자로 self를 받음","클래스 메서드는 @classmethod로 cls를 받음","정적 메서드는 @staticmethod로 self·cls 없이 동작"],"shouldInclude":["대안 생성자 패턴","상속 시 cls의 역할"],"commonMistakes":["정적 메서드는 인스턴스를 전달받지 않아도 self가 자동으로 제공된다고 설명"]}'::jsonb
WHERE id = '01M8J9KY63Q3R8DB9SEPMDVZ65';

-- CppLang / ELEMENTARY: 복사 생성자와 대입 연산자, 얕은 복사와 깊은 복사를 설명하세요.
-- "포인터 멤버가 있으면 깊은 복사를 직접 구현"은 비소유(관찰용) 포인터에는 맞지 않는다.
-- 소유하는 raw 포인터와 비소유 포인터의 복사 정책을 구분하고, 이중 해제 방지 기준은 유지한다
UPDATE questions
SET evaluation_criteria = '{"mustInclude":["기본 복사는 멤버를 그대로 복사(얕은 복사)","소유하는 raw 포인터 멤버는 기본 복사 시 같은 대상을 가리켜 이중 해제가 생기므로 의도한 소유권에 맞는 복사 정책(깊은 복사 등)을 직접 구현해야 하고, 비소유 포인터는 복사본이 같은 객체를 가리킬 수 있음","이중 해제와 메모리 누수 방지"],"shouldInclude":["Rule of Three","copy-and-swap","복사 금지(= delete)나 소유권 이전(이동)도 정책의 선택지"],"commonMistakes":["기본 복사 생성자가 포인터가 가리키는 대상까지 복사한다고 설명"]}'::jsonb
WHERE id = '01M8J9KY8V2R6PTM8P8A4NKRJZ';
