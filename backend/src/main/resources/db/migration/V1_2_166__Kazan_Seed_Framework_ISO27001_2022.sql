-- Oba Database Schema - Kazan: Seed Framework ISO/IEC 27001:2022
-- V1_2_166__Kazan_Seed_Framework_ISO27001_2022.sql
--
-- Seeds the framework ISO/IEC 27001:2022 and the 93 reference controls of its
-- Annex A as requirements: A.5 Organizational (37), A.6 People (8), A.7 Physical
-- (14) and A.8 Technological (34), in document order. Only the identifier and the
-- short title of each control are stored, never the text of the standard. The key
-- of a requirement is the framework key, a slash and the code.
--
-- The seed holds no organization data: applicability and the links of controls to
-- requirements are per organization and are written through the API.

-- =====================================================
-- 1. Framework
-- =====================================================

INSERT INTO kazan.compliance_frameworks (key, name, version, publisher, description)
VALUES ('ISO27001:2022', 'ISO/IEC 27001', '2022', 'ISO/IEC',
        'Information security management systems: requirements and the Annex A reference controls.');

-- =====================================================
-- 2. Annex A requirements
-- =====================================================

INSERT INTO kazan.compliance_requirements (framework_id, key, code, title, theme, sort_order)
SELECT f.id, f.key || '/' || r.code, r.code, r.title, r.theme::kazan_compliance_requirement_theme_enum, r.sort_order
FROM kazan.compliance_frameworks f
CROSS JOIN (VALUES
    ('A.5.1', 'Policies for information security', 'ORGANIZATIONAL', 1),
    ('A.5.2', 'Information security roles and responsibilities', 'ORGANIZATIONAL', 2),
    ('A.5.3', 'Segregation of duties', 'ORGANIZATIONAL', 3),
    ('A.5.4', 'Management responsibilities', 'ORGANIZATIONAL', 4),
    ('A.5.5', 'Contact with authorities', 'ORGANIZATIONAL', 5),
    ('A.5.6', 'Contact with special interest groups', 'ORGANIZATIONAL', 6),
    ('A.5.7', 'Threat intelligence', 'ORGANIZATIONAL', 7),
    ('A.5.8', 'Information security in project management', 'ORGANIZATIONAL', 8),
    ('A.5.9', 'Inventory of information and other associated assets', 'ORGANIZATIONAL', 9),
    ('A.5.10', 'Acceptable use of information and other associated assets', 'ORGANIZATIONAL', 10),
    ('A.5.11', 'Return of assets', 'ORGANIZATIONAL', 11),
    ('A.5.12', 'Classification of information', 'ORGANIZATIONAL', 12),
    ('A.5.13', 'Labelling of information', 'ORGANIZATIONAL', 13),
    ('A.5.14', 'Information transfer', 'ORGANIZATIONAL', 14),
    ('A.5.15', 'Access control', 'ORGANIZATIONAL', 15),
    ('A.5.16', 'Identity management', 'ORGANIZATIONAL', 16),
    ('A.5.17', 'Authentication information', 'ORGANIZATIONAL', 17),
    ('A.5.18', 'Access rights', 'ORGANIZATIONAL', 18),
    ('A.5.19', 'Information security in supplier relationships', 'ORGANIZATIONAL', 19),
    ('A.5.20', 'Addressing information security within supplier agreements', 'ORGANIZATIONAL', 20),
    ('A.5.21', 'Managing information security in the ICT supply chain', 'ORGANIZATIONAL', 21),
    ('A.5.22', 'Monitoring, review and change management of supplier services', 'ORGANIZATIONAL', 22),
    ('A.5.23', 'Information security for use of cloud services', 'ORGANIZATIONAL', 23),
    ('A.5.24', 'Information security incident management planning and preparation', 'ORGANIZATIONAL', 24),
    ('A.5.25', 'Assessment and decision on information security events', 'ORGANIZATIONAL', 25),
    ('A.5.26', 'Response to information security incidents', 'ORGANIZATIONAL', 26),
    ('A.5.27', 'Learning from information security incidents', 'ORGANIZATIONAL', 27),
    ('A.5.28', 'Collection of evidence', 'ORGANIZATIONAL', 28),
    ('A.5.29', 'Information security during disruption', 'ORGANIZATIONAL', 29),
    ('A.5.30', 'ICT readiness for business continuity', 'ORGANIZATIONAL', 30),
    ('A.5.31', 'Legal, statutory, regulatory and contractual requirements', 'ORGANIZATIONAL', 31),
    ('A.5.32', 'Intellectual property rights', 'ORGANIZATIONAL', 32),
    ('A.5.33', 'Protection of records', 'ORGANIZATIONAL', 33),
    ('A.5.34', 'Privacy and protection of PII', 'ORGANIZATIONAL', 34),
    ('A.5.35', 'Independent review of information security', 'ORGANIZATIONAL', 35),
    ('A.5.36', 'Compliance with policies, rules and standards for information security', 'ORGANIZATIONAL', 36),
    ('A.5.37', 'Documented operating procedures', 'ORGANIZATIONAL', 37),
    ('A.6.1', 'Screening', 'PEOPLE', 38),
    ('A.6.2', 'Terms and conditions of employment', 'PEOPLE', 39),
    ('A.6.3', 'Information security awareness, education and training', 'PEOPLE', 40),
    ('A.6.4', 'Disciplinary process', 'PEOPLE', 41),
    ('A.6.5', 'Responsibilities after termination or change of employment', 'PEOPLE', 42),
    ('A.6.6', 'Confidentiality or non-disclosure agreements', 'PEOPLE', 43),
    ('A.6.7', 'Remote working', 'PEOPLE', 44),
    ('A.6.8', 'Information security event reporting', 'PEOPLE', 45),
    ('A.7.1', 'Physical security perimeters', 'PHYSICAL', 46),
    ('A.7.2', 'Physical entry', 'PHYSICAL', 47),
    ('A.7.3', 'Securing offices, rooms and facilities', 'PHYSICAL', 48),
    ('A.7.4', 'Physical security monitoring', 'PHYSICAL', 49),
    ('A.7.5', 'Protecting against physical and environmental threats', 'PHYSICAL', 50),
    ('A.7.6', 'Working in secure areas', 'PHYSICAL', 51),
    ('A.7.7', 'Clear desk and clear screen', 'PHYSICAL', 52),
    ('A.7.8', 'Equipment siting and protection', 'PHYSICAL', 53),
    ('A.7.9', 'Security of assets off-premises', 'PHYSICAL', 54),
    ('A.7.10', 'Storage media', 'PHYSICAL', 55),
    ('A.7.11', 'Supporting utilities', 'PHYSICAL', 56),
    ('A.7.12', 'Cabling security', 'PHYSICAL', 57),
    ('A.7.13', 'Equipment maintenance', 'PHYSICAL', 58),
    ('A.7.14', 'Secure disposal or re-use of equipment', 'PHYSICAL', 59),
    ('A.8.1', 'User endpoint devices', 'TECHNOLOGICAL', 60),
    ('A.8.2', 'Privileged access rights', 'TECHNOLOGICAL', 61),
    ('A.8.3', 'Information access restriction', 'TECHNOLOGICAL', 62),
    ('A.8.4', 'Access to source code', 'TECHNOLOGICAL', 63),
    ('A.8.5', 'Secure authentication', 'TECHNOLOGICAL', 64),
    ('A.8.6', 'Capacity management', 'TECHNOLOGICAL', 65),
    ('A.8.7', 'Protection against malware', 'TECHNOLOGICAL', 66),
    ('A.8.8', 'Management of technical vulnerabilities', 'TECHNOLOGICAL', 67),
    ('A.8.9', 'Configuration management', 'TECHNOLOGICAL', 68),
    ('A.8.10', 'Information deletion', 'TECHNOLOGICAL', 69),
    ('A.8.11', 'Data masking', 'TECHNOLOGICAL', 70),
    ('A.8.12', 'Data leakage prevention', 'TECHNOLOGICAL', 71),
    ('A.8.13', 'Information backup', 'TECHNOLOGICAL', 72),
    ('A.8.14', 'Redundancy of information processing facilities', 'TECHNOLOGICAL', 73),
    ('A.8.15', 'Logging', 'TECHNOLOGICAL', 74),
    ('A.8.16', 'Monitoring activities', 'TECHNOLOGICAL', 75),
    ('A.8.17', 'Clock synchronization', 'TECHNOLOGICAL', 76),
    ('A.8.18', 'Use of privileged utility programs', 'TECHNOLOGICAL', 77),
    ('A.8.19', 'Installation of software on operational systems', 'TECHNOLOGICAL', 78),
    ('A.8.20', 'Networks security', 'TECHNOLOGICAL', 79),
    ('A.8.21', 'Security of network services', 'TECHNOLOGICAL', 80),
    ('A.8.22', 'Segregation of networks', 'TECHNOLOGICAL', 81),
    ('A.8.23', 'Web filtering', 'TECHNOLOGICAL', 82),
    ('A.8.24', 'Use of cryptography', 'TECHNOLOGICAL', 83),
    ('A.8.25', 'Secure development life cycle', 'TECHNOLOGICAL', 84),
    ('A.8.26', 'Application security requirements', 'TECHNOLOGICAL', 85),
    ('A.8.27', 'Secure system architecture and engineering principles', 'TECHNOLOGICAL', 86),
    ('A.8.28', 'Secure coding', 'TECHNOLOGICAL', 87),
    ('A.8.29', 'Security testing in development and acceptance', 'TECHNOLOGICAL', 88),
    ('A.8.30', 'Outsourced development', 'TECHNOLOGICAL', 89),
    ('A.8.31', 'Separation of development, test and production environments', 'TECHNOLOGICAL', 90),
    ('A.8.32', 'Change management', 'TECHNOLOGICAL', 91),
    ('A.8.33', 'Test information', 'TECHNOLOGICAL', 92),
    ('A.8.34', 'Protection of information systems during audit testing', 'TECHNOLOGICAL', 93)
) AS r (code, title, theme, sort_order)
WHERE f.key = 'ISO27001:2022';
