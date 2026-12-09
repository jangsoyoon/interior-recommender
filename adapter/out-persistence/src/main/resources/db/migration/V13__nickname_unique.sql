-- 닉네임은 활동 중인 회원 사이에서 하나 (대소문자 구분 없이). 탈퇴한 회원("탈퇴한 회원")은 빼고 센다.
-- 이미 겹치는 닉네임이 있으면 나중에 가입한 쪽 뒤에 회원 번호 앞 4자리를 붙여 정리한다.
with duplicated as (
    select member_id,
           row_number() over (partition by lower(nickname) order by joined_at, member_id) as rn
    from member
    where status = 'ACTIVE'
)
update member m
set nickname = left(m.nickname, 15) || '_' || left(m.member_id, 4)
from duplicated d
where m.member_id = d.member_id
  and d.rn > 1;

create unique index uq_member_nickname_active on member (lower(nickname)) where status = 'ACTIVE';
