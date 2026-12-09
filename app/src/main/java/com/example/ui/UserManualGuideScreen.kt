package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class GuideCategory(val label: String) {
    ALL("সব দেখুন"),
    OT_INPUT("ওটি ইনপুট ও টেবিল"),
    SALARY("সেলারি ও বাটন"),
    SETTINGS("সেটিংস ও রিমাইন্ডার"),
    BACKUP("প্রোফাইল ও ব্যাকআপ")
}

@Composable
fun UserManualGuideScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var selectedCategory by remember { mutableStateOf(GuideCategory.ALL) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6FB))
    ) {
        // Header Banner matching app theme
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF1ABC9C), Color(0xFF16A085))
                    ),
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                )
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .align(Alignment.Center)
                    .fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("guide_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "ফিরে যান",
                        tint = Color.White
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "User and manual guide",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "অ্যাপ ব্যবহারের সম্পূর্ণ ও বিস্তারিত নির্দেশিকা",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.18f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Category Filter Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GuideCategory.entries.forEach { category ->
                val isSelected = selectedCategory == category
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isSelected) Color(0xFF16A085) else Color.White,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) Color(0xFF16A085) else Color(0xFFD5DCE4)
                    ),
                    shadowElevation = if (isSelected) 2.dp else 0.dp,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { selectedCategory = category }
                        .testTag("guide_filter_${category.name.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = category.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else Color(0xFF34495E),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Scrollable Manual Content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .testTag("guide_scroll_container"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (selectedCategory == GuideCategory.ALL || selectedCategory == GuideCategory.OT_INPUT) {
                    GuideSectionCard(
                        number = "১",
                        title = "দ্রুত ওটি (OT), অনুপস্থিত ও ছুটি ইনপুট",
                        icon = Icons.Default.Edit,
                        accentColor = Color(0xFF16A085),
                        accentBg = Color(0xFFE0F2F1)
                    ) {
                        GuideBullet(
                            title = "দিন সিলেক্ট করে এডিট করা:",
                            body = "মূল টেবিলের যেকোনো তারিখের সারিতে একবার ট্যাপ বা ডাবল-ট্যাপ করলে ঐ দিনের OT এডিট উইন্ডো খুলবে।"
                        )
                        GuideBullet(
                            title = "সাধারণ ও দ্রুত OT ঘন্টা (Quick Response):",
                            body = "বক্সে সরাসরি সংখ্যা লিখুন অথবা নিচের 'দ্রুত ওটি ঘন্টা (Quick Response)' বাটন (0, 2, 3, 5, 8) থেকে যেকোনো একটিতে ট্যাপ করে দ্রুত ইনপুট দিন। সীমা -24 থেকে 24 ঘন্টা (তবে 0 থেকে 1-এর মাঝের ভগ্নাংশ যেমন 0.5 গ্রহণ করা হয় না)।"
                        )
                        GuideBullet(
                            title = "অনুপস্থিত (000) ও নোট:",
                            body = "কোনো দিন অনুপস্থিত থাকলে বক্সে 000 লিখুন অথবা '000 (অনুপস্থিত)' বাটনে ট্যাপ করুন। সিলেক্ট করলে নিচে 'নোট' লেখার ঘর খুলবে; চাইলে কারণ লিখতে পারেন। নোট খালি রাখলে টেবিলে শুধু 'অনুপস্থিত' দেখাবে।"
                        )
                        GuideBullet(
                            title = "ছুটির দিন (0000) ও নোট:",
                            body = "সরকারি বা ব্যক্তিগত ছুটি হলে 0000 লিখুন অথবা '0000 (ছুটির দিন)' বাটনে ট্যাপ করুন। এখানেও চাইলে নোট যোগ করা যাবে, আর খালি রাখলে শুধু 'ছুটির দিন' দেখাবে।"
                        )
                        GuideBullet(
                            title = "হিসাব ডিলিট (মুছে ফেলা):",
                            body = "আগে থেকে সেভ করা কোনো তারিখের সারিতে লং-প্রেস (চেপে ধরে রাখা) করলে ডিলিট করার কনফার্মেশন বক্স আসবে। অথবা এডিট উইন্ডোতে সব ঘর খালি রেখে 'সংরক্ষণ' চাপলেও ঐ দিনের এন্ট্রি মুছে যাবে।"
                        )
                    }

                    GuideSectionCard(
                        number = "২",
                        title = "GOT, EOT ও ছুটির দিনের বিশেষ হিসাব নিয়ম",
                        icon = Icons.Default.DateRange,
                        accentColor = Color(0xFF2980B9),
                        accentBg = Color(0xFFE3F2FD)
                    ) {
                        GuideFormulaHighlight(
                            label = "সাধারণ কর্মদিবস (Normal Working Day)",
                            detail = "প্রথম ২ ঘন্টা পর্যন্ত = GOT এবং ২ ঘন্টার অতিরিক্ত সব ঘন্টা = EOT। যেমন: ৫ ঘন্টা ওটি করলে GOT = 2 এবং EOT = 3।"
                        )
                        GuideFormulaHighlight(
                            label = "সাপ্তাহিক ছুটির দিন (Off Day — যেমন শুক্রবার)",
                            detail = "ছুটির দিনে কাজ করলে সাধারণত পুরো সময়ই EOT হিসেবে গণনা হয় (GOT = 0)। যেমন: ৮ ঘন্টা করলে GOT = 0, EOT = 8।"
                        )
                        GuideBullet(
                            title = "ছুটির দিনে মাইনাস (-) বা -0 নিয়ম:",
                            body = "যদি কোনো ছুটির দিনে সাধারণ কর্মদিবসের নিয়মে (প্রথম ২ ঘন্টা GOT + বাকিটা EOT) হিসাব করতে চান, তবে সংখ্যার আগে মাইনাস চিহ্ন দিন—যেমন -8 লিখলে GOT = 2 ও EOT = 6 হবে। আর ছুটির দিনে স্বাভাবিক ০ ঘন্টা ডিউটি বোঝাতে -0 ব্যবহার করতে পারেন।"
                        )
                        GuideBullet(
                            title = "Night Bill ও Others Bill ইনপুট:",
                            body = "সেটিংস থেকে Customize Night bill বা Others bill চালু থাকলে এডিট উইন্ডোতে Night Bill (৳) ও Others Bill (৳) লেখার ঘর আসবে। এখানে সরাসরি টাকার পরিমাণ (যেমন: 100, 200, 50) লিখুন। অনুপস্থিত (000) বা ছুটির দিন (0000) দিলে বিল ০ হয়ে যাবে।"
                        )
                        GuideTipBox(
                            title = "টেবিলের রঙের মানে",
                            items = listOf(
                                "হলুদ সারি ও নীল গোল তারিখ = আজকের দিন (Today)",
                                "সবুজ সারি = সাপ্তাহিক ছুটি বা ম্যানুয়াল ছুটির দিন",
                                "লালচে সারি = অনুপস্থিত দিন (Absent)",
                                "সর্বশেষ নীল সারি (Total Hours) = পুরো মাসের মোট ঘন্টা ও বিলের যোগফল"
                            )
                        )
                    }
                }

                if (selectedCategory == GuideCategory.ALL || selectedCategory == GuideCategory.SALARY) {
                    GuideSectionCard(
                        number = "৩",
                        title = "Salary, Basic, OT Rate, Bonus ও Advance ব্যবহার",
                        icon = Icons.Default.Star,
                        accentColor = Color(0xFF27AE60),
                        accentBg = Color(0xFFE8F5E9)
                    ) {
                        GuideBullet(
                            title = "একবার ট্যাপ করে পরিবর্তন করুন:",
                            body = "সেলারি বক্সের এডিট করা যায় এমন যেকোনো সারির (Salary, OT Rate, Attendance Bonus, Absent অথবা Advance) ওপর একবার ট্যাপ (Single Tap) করলেই নতুন মান লেখার উইন্ডো খুলবে।"
                        )
                        GuideBullet(
                            title = "Salary, Basic, OT Rate ও Bonus-এর অটো-ফিল নিয়ম:",
                            body = "যেকোনো মাসে Salary, Basic, OT Rate (Auto সূত্র বা Custom মান), Absent মোড অথবা Attendance Bonus সেট করলে তা ঐ মাস থেকে পরবর্তী সব মাসে স্বয়ংক্রিয়ভাবে অটো-ফিল হয়ে যাবে, কিন্তু আগের মাসগুলোর হিসাব পরিবর্তন হবে না।"
                        )
                        GuideBullet(
                            title = "Salary ও Basic ইনপুট:",
                            body = "Salary সারিতে ট্যাপ করলে একই সাথে Salary এবং Basic ইনপুট করার বক্স খুলবে। নিচে আপনার দেওয়া Basic অনুযায়ী Basic / 104 ও Basic / 30-এর তাৎক্ষণিক হিসাব প্রিভিউ দেখাবে।"
                        )
                        GuideBullet(
                            title = "OT Rate (Auto ও Custom সুইচ):",
                            body = "OT Rate সারিতে ট্যাপ করে Auto এবং Custom মোডের মধ্যে সুইচ করতে পারবেন। Auto মোডে ডিফল্ট সূত্র হলো Basic / 104 এবং সূত্রটি এডিটযোগ্য (সূত্রে Basic ও Salary উভয়ই ব্যবহার করা যায়)। আর Custom মোডে সরাসরি প্রতি ঘন্টার ওটি টাকা (যেমন 85.50 বা 100) ইনপুট করা যাবে।"
                        )
                        GuideBullet(
                            title = "Attendance Bonus ও Absent (Auto / Custom):",
                            body = "মাসে ১ দিনও অনুপস্থিত (000) থাকলে ঐ মাসের Attendance Bonus স্বয়ংক্রিয়ভাবে ৳ 0 হয়ে যাবে। অনুপস্থিত দিন প্রতি টাকা কাটার জন্য Absent সারিতে ট্যাপ করে Auto (সূত্র: Basic / 30) অথবা Custom (নিজস্ব প্রতিদিনের কাটার পরিমাণ) মোড বেছে নিতে পারেন; সারির পাশে ব্র্যাকেটে মোট অনুপস্থিত দিন দেখাবে।"
                        )
                        GuideBullet(
                            title = "Advance, OT Salary, Night ও Others Bill রো:",
                            body = "Advance প্রতি মাসের জন্য আলাদাভাবে সেট হয়। OT Salary (GOT) ঘরে মোট OT ঘন্টার টাকা, Night Bill চালু থাকলে Night Bill রো ও Others bill সেটিং চালু থাকলে Others Bill রো দেখাবে।"
                        )
                    }

                    GuideSectionCard(
                        number = "৪",
                        title = "Payslip, Extra Salary ও Final Salary হিসাব",
                        icon = Icons.Default.CheckCircle,
                        accentColor = Color(0xFF8E44AD),
                        accentBg = Color(0xFFF3E5F5)
                    ) {
                        GuideFormulaHighlight(
                            label = "Payslip",
                            detail = "(Salary + Attendance Bonus + GOT × OT Rate) - Advance - Absent"
                        )
                        GuideFormulaHighlight(
                            label = "Extra Salary",
                            detail = "(EOT × OT Rate) + Night Bill + Others Bill"
                        )
                        GuideFormulaHighlight(
                            label = "Final Salary",
                            detail = "Payslip + Extra Salary (মাসের সর্বমোট প্রাপ্য টাকা)"
                        )
                        GuideBullet(
                            title = "Final Salary-এর নিচের ছোট বাটন (✓ adv, ✓ night, ✓ others):",
                            body = "কোনো মাসে Advance, Night Bill বা Others Bill থাকলে Final Salary কার্ডের বাম দিকে ছোট ছোট বাটন দেখাবে। যেগুলোতে টিক চিহ্ন (✓) ও উজ্জ্বল ব্যাকগ্রাউন্ড থাকবে, সেগুলো Final Salary হিসাবে যুক্ত আছে।"
                        )
                        GuideTipBox(
                            title = "টগল বাটনের কাজ",
                            items = listOf(
                                "adv ট্যাপ করে বন্ধ করলে: Advance কাটা ছাড়া Final Salary কত হবে তা দেখাবে।",
                                "night ট্যাপ করে বন্ধ করলে: Night Bill ছাড়া Extra Salary ও Final Salary দেখাবে।",
                                "others ট্যাপ করে বন্ধ করলে: Others Bill ছাড়া Extra Salary ও Final Salary দেখাবে।"
                            )
                        )
                    }
                }

                if (selectedCategory == GuideCategory.ALL || selectedCategory == GuideCategory.SETTINGS) {
                    GuideSectionCard(
                        number = "৫",
                        title = "Settings (⚙) অপশনসমূহের বিস্তারিত",
                        icon = Icons.Default.Settings,
                        accentColor = Color(0xFFE67E22),
                        accentBg = Color(0xFFFFF3E0)
                    ) {
                        GuideBullet(
                            title = "দৈনিক ওটি রিমাইন্ডার (Daily Reminder):",
                            body = "এটি চালু করে পছন্দের সময় সেট করে দিন। প্রতিদিন ঠিক ঐ সময়ে অ্যাপ চেক করবে আপনার আজকের ওটি এন্ট্রি ফাঁকা আছে কি না—ফাঁকা থাকলে নোটিফিকেশন দিয়ে আজকের ওটি যোগ করার কথা মনে করিয়ে দেবে।"
                        )
                        GuideBullet(
                            title = "সাপ্তাহিক ছুটির দিন (Off Day):",
                            body = "Friday থেকে Thursday-এর মধ্যে যেকোনো দিনকে সাপ্তাহিক ছুটি হিসেবে বেছে নিতে পারেন। নির্বাচিত দিনটি সব ছুটির দিনের নিয়মে সবুজ রঙে দেখাবে।"
                        )
                        GuideBullet(
                            title = "Customize Night bill (ডিফল্ট চালু):",
                            body = "চালু থাকলে টেবিলে N/B কলাম, এডিট উইন্ডোতে Night Bill (৳) ফিল্ড ও সেলারি লিস্টে Night Bill রো দেখাবে। বন্ধ করলে টেবিল ও সেলারি লিস্ট থেকে নাইট বিল সরে যাবে এবং হিসাব শূন্য ধরা হবে।"
                        )
                        GuideBullet(
                            title = "Others bill (ডিফল্ট বন্ধ):",
                            body = "প্রয়োজন অনুযায়ী চালু করলে টেবিলে Others কলাম, এডিট উইন্ডোতে Others Bill (৳) ফিল্ড, সেলারি কার্ডে Others Bill রো এবং বিল থাকলে Final Salary কার্ডে others বাটন দেখাবে।"
                        )
                        GuideBullet(
                            title = "Field Visibility ও মাসভিত্তিক নিয়ম:",
                            body = "Field Visibility থেকে Absent, Advance ও OT Salary (GOT) রো চালু/বন্ধ রাখতে পারেন। Off Day, Night/Others Bill ও Field Visibility সবই যেই মাসে পরিবর্তন করবেন সেই মাস ও পরবর্তী মাসগুলোতে প্রযোজ্য হবে—আগের মাস আগের মতোই থাকবে।"
                        )
                    }
                }

                if (selectedCategory == GuideCategory.ALL || selectedCategory == GuideCategory.BACKUP) {
                    GuideSectionCard(
                        number = "৬",
                        title = "একাধিক ইউজার, Google Sync ও Backup/Restore",
                        icon = Icons.Default.AccountCircle,
                        accentColor = Color(0xFF00897B),
                        accentBg = Color(0xFFE0F7FA)
                    ) {
                        GuideBullet(
                            title = "User, Year ও Month পরিবর্তন:",
                            body = "উপরের বাম দিকের ড্রপডাউন থেকে User 1, User 2, User 3 বা লগইন করা Google অ্যাকাউন্ট বেছে নিন। প্রতিটি ইউজারের জন্য আলাদা হিসাব সংরক্ষিত থাকে। পাশের Year ও Month ড্রপডাউন দিয়ে যেকোনো মাসের হিসাব দেখতে পারবেন।"
                        )
                        GuideBullet(
                            title = "Google Sign-In ও ক্লাউড সিঙ্ক:",
                            body = "উপরের গোল প্রোফাইল আইকনে (বা 'H') ট্যাপ করে Google Sign-In করলে আপনার সব মাসের ওটি এবং সেটিংস অনলাইনে Firebase-এ স্বয়ংক্রিয়ভাবে ব্যাকআপ থাকবে। ডিভাইস পরিবর্তন করলেও লগইন করে ডাটা ফিরে পাবেন।"
                        )
                        GuideBullet(
                            title = "লোকাল Backup ও Restore:",
                            body = "মূল পেজের একদম নিচে 'Backup' বাটনে ট্যাপ করে ফোনে একটি .json ফাইল হিসেবে সম্পূর্ণ ডাটা সেভ করে রাখতে পারেন। পরে 'Restore' বাটনে চাপ দিয়ে সেই ফাইলটি সিলেক্ট করলেই সব ডাটা অ্যাপে ফিরে আসবে।"
                        )
                        GuideBullet(
                            title = "৩-লাইন মেনু (☰):",
                            body = "উপরের বাম কোণায় ☰ আইকনে ট্যাপ করলে ডেভেলপার পরিচিতি ও সরাসরি যোগাযোগের (WhatsApp / Facebook / Telegram) লিংক পাবেন।"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun GuideSectionCard(
    number: String,
    title: String,
    icon: ImageVector,
    accentColor: Color,
    accentBg: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentBg)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "অধ্যায় $number",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1F2937)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFFEDF2F7), thickness = 1.dp)

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@Composable
private fun GuideBullet(
    title: String,
    body: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(Color(0xFF16A085))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1F2937)
            )
            Text(
                text = body,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = Color(0xFF4B5563)
            )
        }
    }
}

@Composable
private fun GuideFormulaHighlight(
    label: String,
    detail: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF8FAFC))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF0F766E)
        )
        Text(
            text = detail,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = Color(0xFF334155)
        )
    }
}

@Composable
private fun GuideTipBox(
    title: String,
    items: List<String>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF0FDF4))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF166534)
        )
        items.forEach { item ->
            Text(
                text = "• $item",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Color(0xFF14532D)
            )
        }
    }
}
