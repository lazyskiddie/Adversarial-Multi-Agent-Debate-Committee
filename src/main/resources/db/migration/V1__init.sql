create table merchants (
  id varchar(20) primary key,
  name varchar(120) not null,
  country char(2) not null,
  mcc varchar(8) not null,
  monthly_volume decimal(14,2) not null,
  avg_ticket decimal(10,2) not null,
  chargeback_rate decimal(5,2) not null,
  refund_rate decimal(5,2) not null,
  years_in_business decimal(4,1) not null,
  kyc_status varchar(20) not null,
  sanctions_hit boolean not null
);

create table policy_clauses (
  code varchar(20) primary key,
  title varchar(120) not null,
  clause_text text not null
);

create table cases (
  id char(36) primary key,
  merchant_id varchar(20) not null,
  rounds int not null,
  status varchar(20) not null,
  created_at timestamp not null default current_timestamp,
  foreign key (merchant_id) references merchants(id)
);

create table debate_events (
  id bigint auto_increment primary key,
  case_id char(36) not null,
  type varchar(30) not null,
  agent varchar(20),
  round_no int not null default 0,
  content mediumtext,
  data json,
  created_at timestamp not null default current_timestamp,
  index idx_events_case (case_id, id)
);

create table claims (
  id bigint auto_increment primary key,
  case_id char(36) not null,
  agent varchar(20) not null,
  round_no int not null,
  claim_text text,
  claim_type varchar(20),
  source_id varchar(60),
  field_name varchar(60),
  stated_value varchar(120),
  status varchar(20) not null,
  actual_value varchar(120),
  index idx_claims_case (case_id)
);

create table verdicts (
  case_id char(36) primary key,
  advocate_score int not null,
  skeptic_score int not null,
  advocate_fact_ratio double not null,
  skeptic_fact_ratio double not null,
  recommendation varchar(20) not null,
  confidence double not null,
  rationale text,
  key_points json
);

create table decisions (
  case_id char(36) primary key,
  decision varchar(20) not null,
  note text,
  decided_by varchar(80) not null,
  decided_at timestamp not null default current_timestamp
);
