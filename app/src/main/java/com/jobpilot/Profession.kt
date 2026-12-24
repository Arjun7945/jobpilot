package com.jobpilot

/**
 * Lines of work, each with job titles and skills to tap in the first start. They are suggestions and nothing more: the user
 * can type any title and skill, and only what they chose decides about a job.
 */
enum class Profession(val label: String, val titles: List<String>, val skills: List<String>) {
    SOFTWARE(
        "Software and IT", listOf("Software engineer", "Full stack developer", "Backend developer", "Frontend developer", "Mobile developer", "QA engineer", "DevOps engineer"),
        listOf("Java", "Python", "JavaScript", "TypeScript", "React", "Angular", "Node.js", "Spring Boot", "Flutter", "Android", "C#", "PHP", "SQL", "AWS", "Docker", "Selenium"),
    ),
    DATA(
        "Data and AI", listOf("Data analyst", "Data scientist", "Data engineer", "Business analyst", "Machine learning engineer"),
        listOf("SQL", "Python", "Excel", "Power BI", "Tableau", "Machine learning", "Statistics", "ETL", "Spark", "Data visualization"),
    ),
    DESIGN(
        "Design and creative", listOf("Graphic designer", "UI UX designer", "Video editor", "Content writer", "Photographer"),
        listOf("Figma", "Photoshop", "Illustrator", "Canva", "UI design", "UX research", "Video editing", "Premiere Pro", "After Effects", "Copywriting"),
    ),
    MARKETING(
        "Marketing", listOf("Digital marketing executive", "Marketing manager", "SEO specialist", "Social media manager"),
        listOf("Digital marketing", "SEO", "Google Ads", "Social media", "Content marketing", "Email marketing", "Branding", "Market research", "Google Analytics"),
    ),
    SALES(
        "Sales and business", listOf("Sales executive", "Business development executive", "Sales manager", "Relationship manager"),
        listOf("Sales", "Business development", "Lead generation", "Negotiation", "CRM", "Salesforce", "Cold calling", "Client relationship", "Field sales", "B2B"),
    ),
    FINANCE(
        "Finance and accounts", listOf("Accountant", "Accounts executive", "Financial analyst", "Auditor", "Tax consultant"),
        listOf("Accounting", "Tally", "GST", "Taxation", "Excel", "Audit", "Bookkeeping", "Payroll", "SAP", "Financial analysis", "QuickBooks"),
    ),
    HR(
        "Human resources", listOf("HR executive", "Recruiter", "HR manager", "Talent acquisition specialist"),
        listOf("Recruitment", "Talent acquisition", "Payroll", "Onboarding", "Employee relations", "HR operations", "Sourcing", "Excel"),
    ),
    SUPPORT(
        "Customer support", listOf("Customer support executive", "Customer service associate", "Technical support engineer"),
        listOf("Customer support", "Customer service", "Communication", "Voice process", "Non voice", "Email support", "Chat support", "CRM", "English", "Hindi"),
    ),
    HEALTH(
        "Healthcare", listOf("Staff nurse", "Pharmacist", "Lab technician", "Physiotherapist", "Medical coder"),
        listOf("Nursing", "Patient care", "Pharmacy", "Medical coding", "Physiotherapy", "Clinical research", "Laboratory", "Radiology", "First aid"),
    ),
    TEACHING(
        "Teaching and training", listOf("Teacher", "Tutor", "Lecturer", "Trainer"),
        listOf("Teaching", "Lesson planning", "Online teaching", "Mathematics", "Science", "English", "Curriculum", "Classroom management", "Training"),
    ),
    ENGINEERING(
        "Mechanical, civil, electrical", listOf("Mechanical engineer", "Civil engineer", "Electrical engineer", "Site engineer", "Production engineer"),
        listOf("AutoCAD", "SolidWorks", "Revit", "Site supervision", "Quality control", "Maintenance", "PLC", "MEP", "Production", "Project planning", "HVAC"),
    ),
    LOGISTICS(
        "Logistics and operations", listOf("Operations executive", "Warehouse supervisor", "Logistics coordinator", "Delivery executive"),
        listOf("Logistics", "Supply chain", "Inventory management", "Warehouse", "Procurement", "Dispatch", "Vendor management", "Excel", "Driving"),
    ),
    HOSPITALITY(
        "Hotel, food and travel", listOf("Chef", "Front office executive", "Restaurant manager", "Housekeeping supervisor"),
        listOf("Cooking", "Food production", "Front office", "Housekeeping", "Guest relations", "Restaurant service", "Hotel management", "Travel booking"),
    ),
    OFFICE(
        "Office and administration", listOf("Office administrator", "Data entry operator", "Receptionist", "Executive assistant"),
        listOf("MS Office", "Excel", "Data entry", "Typing", "Office administration", "Documentation", "Scheduling", "Front desk", "Communication"),
    ),
    OTHER("Something else", emptyList(), emptyList()),
    ;

    companion object {
        fun of(name: String) = entries.firstOrNull { it.name == name }
    }
}
