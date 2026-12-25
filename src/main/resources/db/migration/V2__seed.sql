insert into merchants values
 ('M1001','Bright Cart Electronics','IN','5732',250000.00,4200.00,0.80,2.10,3.0,'VERIFIED',false),
 ('M1002','QuickPharma Online','IN','5122',480000.00,1500.00,1.70,6.40,0.8,'PENDING',false),
 ('M1003','Lucky Spin Gaming','MT','7995',900000.00,60.00,0.60,1.20,2.5,'VERIFIED',false);

insert into policy_clauses values
 ('POL-1.1','Chargeback threshold','Merchants with a chargeback rate above 1.0% must not be onboarded without enhanced due diligence.'),
 ('POL-2.1','KYC requirement','KYC status must be VERIFIED before a merchant can be onboarded.'),
 ('POL-3.1','Sanctions','Any sanctions screening hit requires automatic rejection.'),
 ('POL-4.1','High-risk categories','Merchants in MCC 7995, 5967 or 5122 require manual senior review before onboarding.'),
 ('POL-5.1','New businesses','Merchants with less than 1 year in business require a rolling reserve of 10%.');
