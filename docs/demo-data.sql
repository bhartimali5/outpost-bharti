-- Demo data for the grants directory. LOCAL / DEMO USE ONLY: this is NOT a migration and never runs by itself.
--
--   docker exec -i outpost-postgres psql -U outpost -d outpost -1 -v ON_ERROR_STOP=1 < docs/demo-data.sql
--
-- (-1 runs it as one transaction: either everything is loaded or nothing is.)
--
-- Safe to run again: it first removes the 10 demo grants (fixed ids a0000000-...-0001 to -0010) and inserts them
-- again, so there are never duplicates. It does not touch any other grant, founder or lookup row.
-- To remove the demo grants:  DELETE FROM "grant" WHERE id::text LIKE 'a0000000-0000-4000-8000-0000000000%';
--
-- All names, issuers, amounts and links are FICTIONAL and for demonstration only. Dates are relative to the day the
-- script runs, so "closing this month" and "expired" are always true.
--
-- What it contains (8 visible to founders, 1 expired, 1 draft):
--   issuer type  CENTRAL x4, STATE x2, OTHER x2      type   GRANT x3, SCHEME x3, SUBSIDY x1, INCENTIVE x1
--   amount bands (by max amount)  under 10 lakh x1, 10L-50L x3, 50L-1CR x2, over 1 crore x1, none x1
--   deadlines    closing this month x1, rolling x2, later x5 (always 40+ days away, so never "this month")
-- Stage and sector links use the placeholder names from migration V2 (Idea, FinTech, ...); a link whose name has
-- been renamed since is simply skipped.
-- The text avoids semicolons so the automated test (DemoDataScriptIT) can run this file too. The file is UTF-8
-- (it contains the rupee sign).

DELETE FROM "grant" WHERE id::text LIKE 'a0000000-0000-4000-8000-0000000000%';

INSERT INTO "grant" (id, name, issuing_body, issuing_body_type, type, amount_min, amount_max, amount_display, deadline,
                     summary, eligibility, what_is_funded, how_to_apply, source_url, published, expired)
VALUES
('a0000000-0000-4000-8000-000000000001', 'Startup Seed Support Scheme', 'Department for Startup Promotion', 'CENTRAL', 'SCHEME',
 1000000, 5000000, 'Up to ₹50 lakh', current_date + 60,
 'Seed funding for early-stage startups that are building a product and need money to reach their first customers. Demo data.',
 'Startups less than 2 years old, registered in India, with a working prototype.',
 'Prototype validation, market entry and product trials.',
 'Apply on the department portal with a short pitch and a 12 month plan.',
 'https://example.org/demo/startup-seed-support', true, false),
('a0000000-0000-4000-8000-000000000002', 'Women Founders Growth Grant', 'National Women Enterprise Council', 'CENTRAL', 'GRANT',
 500000, 1000000, 'Up to ₹10 lakh', (date_trunc('month', current_date) + interval '1 month - 1 day')::date,
 'Growth grant for women-led startups that already earn revenue and want to hire and expand. Demo data.',
 'Startups with at least one woman founder holding 51 percent or more of the equity.',
 'Hiring, marketing and equipment.',
 'Submit the online form with your last two quarters of revenue figures.',
 'https://example.org/demo/women-founders-growth', true, false),
('a0000000-0000-4000-8000-000000000003', 'State Innovation Seed Grant', 'State Innovation Council', 'STATE', 'GRANT',
 100000, 500000, 'Up to ₹5 lakh', NULL,
 'Small seed grant from the state innovation council. Open all year with no deadline. Demo data.',
 'Startups headquartered in the state.',
 'Early product work and incubation fees.',
 'Apply at any time through the council website.',
 'https://example.org/demo/state-innovation-seed', true, false),
('a0000000-0000-4000-8000-000000000004', 'MSME Technology Upgrade Subsidy', 'Ministry of Micro, Small and Medium Enterprises', 'CENTRAL', 'SUBSIDY',
 2500000, 15000000, 'Up to ₹1.5 crore', current_date + 120,
 'Subsidy on the cost of buying modern machinery and software for growing manufacturing startups. Demo data.',
 'Registered MSMEs and startups in manufacturing or hardware.',
 'Capital equipment, automation and software licences.',
 'Apply through the ministry portal with quotations from suppliers.',
 'https://example.org/demo/msme-technology-upgrade', true, false),
('a0000000-0000-4000-8000-000000000005', 'Rural Agri Innovation Incentive', 'State Agriculture Department', 'STATE', 'INCENTIVE',
 500000, 2500000, 'Up to ₹25 lakh', current_date + 40,
 'Incentive for startups that bring new technology to farms and food supply chains in rural areas. Demo data.',
 'Agritech startups that pilot their product with farmers in the state.',
 'Field trials, farmer training and logistics.',
 'Apply through the department office with a pilot plan.',
 'https://example.org/demo/rural-agri-incentive', true, false),
('a0000000-0000-4000-8000-000000000006', 'Clean Energy Startup Fund', 'Renewable Energy Development Agency', 'CENTRAL', 'GRANT',
 1000000, 7500000, 'Up to ₹75 lakh', current_date + 90,
 'Grant for startups working on solar, storage and energy efficiency products. Demo data.',
 'Startups with a tested clean energy prototype.',
 'Pilot installations, certification and testing.',
 'Apply on the agency portal. Shortlisted teams present to a panel.',
 'https://example.org/demo/clean-energy-fund', true, false),
('a0000000-0000-4000-8000-000000000007', 'Health Innovation Programme', 'Biotech Research Foundation', 'OTHER', 'SCHEME',
 1500000, 3500000, 'Up to ₹35 lakh', current_date + 45,
 'Programme for startups developing diagnostics, devices and digital health tools. Demo data.',
 'Startups with a clinical or technical partner and a prototype.',
 'Validation studies, regulatory work and pilots with hospitals.',
 'Send an expression of interest to the foundation, then a full proposal if shortlisted.',
 'https://example.org/demo/health-innovation-programme', true, false),
('a0000000-0000-4000-8000-000000000008', 'Early Prototype Grant 2025', 'Department for Startup Promotion', 'CENTRAL', 'GRANT',
 NULL, 2000000, 'Up to ₹20 lakh', current_date - 20,
 'An earlier round that has closed. It stays hidden from founders unless they ask to include expired grants. Demo data.',
 'Startups with an idea and a founding team.',
 'Prototype building.',
 'This round is closed.',
 'https://example.org/demo/early-prototype-2025', true, true),
('a0000000-0000-4000-8000-000000000009', 'Deep Tech Research Matching Grant', 'Science and Technology Board', 'CENTRAL', 'GRANT',
 NULL, 20000000, 'Up to ₹2 crore', current_date + 200,
 'A draft that T-Hub staff are still preparing. Founders cannot see it until it is published. Demo data.',
 'To be confirmed.',
 'Research collaboration with universities.',
 'To be confirmed.',
 'https://example.org/demo/deep-tech-matching', false, false),
('a0000000-0000-4000-8000-000000000010', 'Social Impact Open Scheme', 'Impact Funders Alliance', 'OTHER', 'SCHEME',
 NULL, NULL, 'Varies by project', NULL,
 'Open scheme for startups that solve a social problem. The amount depends on the project and there is no deadline. Demo data.',
 'Startups with a measurable social outcome.',
 'Depends on the project.',
 'Write to the alliance with a one page description of your project.',
 'https://example.org/demo/social-impact-open', true, false);

INSERT INTO grant_stage (grant_id, stage_id)
SELECT v.grant_id, s.id
FROM (VALUES
    ('a0000000-0000-4000-8000-000000000001'::uuid, 'Idea'), ('a0000000-0000-4000-8000-000000000001'::uuid, 'Prototype / MVP'),
    ('a0000000-0000-4000-8000-000000000002'::uuid, 'Early revenue'), ('a0000000-0000-4000-8000-000000000002'::uuid, 'Growth'),
    ('a0000000-0000-4000-8000-000000000003'::uuid, 'Idea'), ('a0000000-0000-4000-8000-000000000003'::uuid, 'Prototype / MVP'),
    ('a0000000-0000-4000-8000-000000000004'::uuid, 'Growth'), ('a0000000-0000-4000-8000-000000000004'::uuid, 'Scale'),
    ('a0000000-0000-4000-8000-000000000005'::uuid, 'Early revenue'), ('a0000000-0000-4000-8000-000000000005'::uuid, 'Growth'),
    ('a0000000-0000-4000-8000-000000000006'::uuid, 'Prototype / MVP'), ('a0000000-0000-4000-8000-000000000006'::uuid, 'Early revenue'),
    ('a0000000-0000-4000-8000-000000000007'::uuid, 'Prototype / MVP'), ('a0000000-0000-4000-8000-000000000007'::uuid, 'Early revenue'),
    ('a0000000-0000-4000-8000-000000000008'::uuid, 'Idea'),
    ('a0000000-0000-4000-8000-000000000009'::uuid, 'Prototype / MVP'),
    ('a0000000-0000-4000-8000-000000000010'::uuid, 'Idea'), ('a0000000-0000-4000-8000-000000000010'::uuid, 'Prototype / MVP'),
    ('a0000000-0000-4000-8000-000000000010'::uuid, 'Early revenue'), ('a0000000-0000-4000-8000-000000000010'::uuid, 'Growth'),
    ('a0000000-0000-4000-8000-000000000010'::uuid, 'Scale')
) AS v(grant_id, stage_name)
JOIN stage s ON s.name = v.stage_name;

INSERT INTO grant_sector (grant_id, sector_id)
SELECT v.grant_id, s.id
FROM (VALUES
    ('a0000000-0000-4000-8000-000000000001'::uuid, 'DeepTech'), ('a0000000-0000-4000-8000-000000000001'::uuid, 'SaaS'),
    ('a0000000-0000-4000-8000-000000000001'::uuid, 'FinTech'),
    ('a0000000-0000-4000-8000-000000000002'::uuid, 'SaaS'), ('a0000000-0000-4000-8000-000000000002'::uuid, 'HealthTech'),
    ('a0000000-0000-4000-8000-000000000002'::uuid, 'EdTech'),
    ('a0000000-0000-4000-8000-000000000003'::uuid, 'DeepTech'), ('a0000000-0000-4000-8000-000000000003'::uuid, 'SaaS'),
    ('a0000000-0000-4000-8000-000000000003'::uuid, 'Other'),
    ('a0000000-0000-4000-8000-000000000004'::uuid, 'CleanTech'), ('a0000000-0000-4000-8000-000000000004'::uuid, 'DeepTech'),
    ('a0000000-0000-4000-8000-000000000005'::uuid, 'AgriTech'),
    ('a0000000-0000-4000-8000-000000000006'::uuid, 'CleanTech'),
    ('a0000000-0000-4000-8000-000000000007'::uuid, 'HealthTech'),
    ('a0000000-0000-4000-8000-000000000008'::uuid, 'SaaS'),
    ('a0000000-0000-4000-8000-000000000009'::uuid, 'DeepTech'),
    ('a0000000-0000-4000-8000-000000000010'::uuid, 'EdTech'), ('a0000000-0000-4000-8000-000000000010'::uuid, 'AgriTech'),
    ('a0000000-0000-4000-8000-000000000010'::uuid, 'Other')
) AS v(grant_id, sector_name)
JOIN sector s ON s.name = v.sector_name;
