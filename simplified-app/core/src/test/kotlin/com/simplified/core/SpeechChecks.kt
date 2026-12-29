package com.simplified.core

import java.time.LocalDateTime

/**
 * What the speech rules make of real sentences, said on Friday 25 December 2026 at 1:10 PM. A line with no indent is
 * what was said ("|" is a pause); the indented lines under it are the tasks. Any change to the rules that changes a line shows here.
 */
object SpeechChecks {
    val now: LocalDateTime = LocalDateTime.parse("2026-12-25T13:10")
    val data = AppData(lists = listOf(TaskList("shop", "Shopping"), TaskList("trip", "Before the trip")))

    fun show(x: SpokenTask): String = buildString {
        append(x.type.name.take(1)).append(" [").append(x.title).append("] ").append(x.date); x.endDate?.let { append("..").append(it) }
        x.time?.let { append(" ").append(it) }; x.endTime?.let { append("-").append(it) }
        if (x.timeChoices.isNotEmpty()) append(" ?").append(x.timeChoices.joinToString("/") { it.time.toString() + (it.end?.let { e -> "-$e" } ?: "") }).append(" '").append(x.timeWords).append("'")
        if (x.dateChoices.isNotEmpty()) append(" d?").append(x.dateChoices.joinToString("/"))
        if (x.repeat.isRepeating) append(" rep=").append(x.repeat.freq).append(x.repeat.interval).append(x.repeat.byDays)
        SmartWords.rule(x.repeat, x.date)?.let { append(" {").append(it).append("}") }; if (x.repeat.holiday != HolidayRule.KEEP) append(" ").append(x.repeat.holiday)
        if (x.priority != Priority.NONE) append(" ").append(x.priority); x.reminders?.let { append(" rem=").append(it) }
        if (x.tentative) append(" tentative"); x.category?.let { append(" #").append(it) }; x.listId?.let { append(" list=").append(it) }
        if (x.note.isNotEmpty()) append("  // ").append(x.note)
    }

    fun failures(): Pair<Int, List<String>> {
        val bad = ArrayList<String>()
        var n = 0
        var said = ""
        val want = ArrayList<String>()
        fun close() {
            if (said.isEmpty()) return
            n++
            val got = Speech.parse(said.replace(" | ", "\n"), now, data).map { show(it) }
            if (got != want) bad += "said \"$said\"\n  expected $want\n  got      $got"
            want.clear()
        }
        for (l in CASES.lines()) {
            if (l.isBlank()) continue
            if (l.startsWith("    ")) want += l.trim() else { close(); said = l }
        }
        close()
        return n to bad
    }

    private const val CASES = """
um so tomorrow I need to call the bank about my card and also buy milk and eggs then on Friday at 5 pm meeting with Meera oh and remind me to pay the electricity bill on 28th that's urgent
    T [Call the bank about my card] 2026-12-26 #finance
    T [Buy milk and eggs] 2026-12-26 d?2026-12-25/2026-12-26  // No day said, so the same day as the task before.
    E [Meeting with Meera] 2026-12-25 17:00 d?2026-12-25/2027-01-01 #work
    T [Pay the electricity bill] 2026-12-28 HIGH rem=[0] #finance
Tomorrow I need to call the bank about my card. Buy milk and eggs. Meeting with Meera on Monday at 5:00 p.m. Remind me to pay the electricity bill on 28th, it's urgent.
    T [Call the bank about my card] 2026-12-26 #finance
    T [Buy milk and eggs] 2026-12-26 d?2026-12-25/2026-12-26  // No day said, so the same day as the task before.
    E [Meeting with Meera] 2026-12-28 17:00 #work
    T [Pay the electricity bill] 2026-12-28 HIGH rem=[0] #finance
call mom at 7
    T [Call mom] 2026-12-25 ?19:00/07:00 'at 7' #family
call mom at 5
    T [Call mom] 2026-12-25 ?17:00/05:00 'at 5' #family
call mom tomorrow at 7
    T [Call mom] 2026-12-26 ?07:00/19:00 'at 7' #family
gym every day at 7 am
    E [Gym] 2026-12-26 07:00 rep=DAILY1[] #health
gym every Monday Wednesday and Friday at 7 in the morning
    E [Gym] 2026-12-28 07:00 rep=WEEKLY1[1, 3, 5] #health
call Rahul on Monday at 5 pm no wait 6 pm
    T [Call Rahul] 2026-12-28 18:00
call Rahul at 5 pm no 6
    T [Call Rahul] 2026-12-25 18:00
submit the report on Monday sorry Tuesday
    T [Submit the report] 2026-12-29
call Rahul, sorry, Rohit about the deck
    T [Call Rohit about the deck] 2026-12-25 #work
buy milk scratch that buy curd
    T [Buy curd] 2026-12-25
buy milk. scratch that. buy curd
    T [Buy curd] 2026-12-25
add milk eggs and bread to my shopping list
    T [Milk eggs and bread] 2026-12-25 list=shop
add milk to the shopping list and call the plumber tomorrow
    T [Milk] 2026-12-25 list=shop
    T [Call the plumber] 2026-12-26
I have three things to do tomorrow. Call the bank, buy milk and pick up the parcel.
    T [Call the bank] 2026-12-26 #finance
    T [Buy milk] 2026-12-26
    T [Pick up the parcel] 2026-12-26
tomorrow I have a lot of things to do first call the bank then buy milk then pick up the parcel
    T [Call the bank] 2026-12-26 #finance
    T [Buy milk] 2026-12-26
    T [Pick up the parcel] 2026-12-26
prepare slides for the 5 pm meeting
    T [Prepare slides for the 5 pm meeting] 2026-12-25 #work
send the Monday report to Meera on Tuesday
    T [Send the Monday report to Meera] 2026-12-29
book a table for Saturday
    T [Book a table for Sat 26 Dec] 2026-12-25 d?2026-12-25/2026-12-26  // The day in the words is what it's for. Pick the day to do it.
dinner with friends on Saturday at 8
    E [Dinner with friends] 2026-12-26 20:00
lunch at 1 and movie at 4
    E [Lunch] 2026-12-26 13:00  // That time has passed today, so tomorrow.
    E [Movie] 2026-12-25 ?16:00/04:00 'at 4'
meeting at 5 pm with Meera and Rahul on Monday
    E [Meeting with Meera and Rahul] 2026-12-28 17:00 #work
read and reply to emails
    T [Read and reply to emails] 2026-12-25
buy a pen and book
    T [Buy a pen and book] 2026-12-25
call mom and dad
    T [Call mom and dad] 2026-12-25 #family
call mom and tell her to buy milk
    T [Call mom and tell her to buy milk] 2026-12-25 #family
Pune trip from 28 to 30 December
    E [Pune trip] 2026-12-28..2026-12-30 #travel
paint job review from 3 to 5 pm tomorrow
    T [Paint job review] 2026-12-26 15:00-17:00
meeting tomorrow from 11 to 1 pm
    E [Meeting] 2026-12-26 11:00-13:00 #work
meeting tomorrow from 10 to 11
    E [Meeting] 2026-12-26 ?10:00-11:00/22:00-23:00 'from 10 to 11' #work
remind me in 20 minutes to check the oven
    T [Check the oven] 2026-12-25 13:30 rem=[0]
remind me to check the oven in 20 minutes
    T [Check the oven] 2026-12-25 13:30 rem=[0]
team dinner on 2nd January at 8 pm remind me an hour before
    E [Team dinner] 2027-01-02 20:00 rem=[60] #work
pay rent on 1st of every month
    T [Pay rent] 2027-01-01 rep=MONTHLY1[] #finance
pay rent every month on the 5th
    T [Pay rent] 2027-01-05 rep=MONTHLY1[] #finance
SIP on 5th every month
    T [SIP] 2027-01-05 rep=MONTHLY1[] #finance
call the plumber | about the leaking tap | buy bulbs
    T [Call the plumber about the leaking tap] 2026-12-25
    T [Buy bulbs] 2026-12-25
call the | plumber | tomorrow evening
    T [Call the plumber in the evening] 2026-12-26  // You said evening. Add a time if you want one.
call mom tomorrow evening
    T [Call mom in the evening] 2026-12-26 #family  // You said evening. Add a time if you want one.
kal subah 7 baje gym
    E [Gym] 2026-12-26 07:00 #health
kal bank ko call karna hai
    T [Bank ko call karna] 2026-12-26 #finance
shaam ko saade paanch baje chai with neighbours
    T [Chai with neighbours] 2026-12-25 17:30
next Friday team lunch
    E [Team lunch] 2027-01-01 #work
submit timesheet next week
    T [Submit timesheet] 2026-12-28 #work  // You said next week, so Monday. Change it if you know the day.
finish the deck before Monday
    T [Finish the deck] 2026-12-27 #work  // Before Mon 28 Dec, so the day before.
pay the credit card bill by 30th December high priority
    T [Pay the credit card bill] 2026-12-30 HIGH #finance
buy important documents folder
    T [Buy important documents folder] 2026-12-25
visit the 2nd floor office tomorrow
    T [Visit the 2nd floor office] 2026-12-26 #work
stay at 5 star hotel in Goa
    T [Stay at 5 star hotel in Goa] 2026-12-25 #travel
wake up at 5:30
    T [Wake up] 2026-12-25 ?17:30/05:30 'at 5:30'
standup at 14:30 tomorrow for 30 minutes
    E [Standup] 2026-12-26 14:30-15:00 #work
wake up at half past 6 tomorrow
    T [Wake up] 2026-12-26 ?06:30/18:30 'at half past 6'
maybe go to the gym on Sunday
    T [Go to the gym] 2026-12-27 tentative #health
weekly review every Friday at 9 pm
    T [Weekly review] 2026-12-25 21:00 rep=WEEKLY1[]
finish the weekly report
    T [Finish the weekly report] 2026-12-25
note that Rahul owes me 500
    N [Rahul owes me 500] 2026-12-25
remind me to call mom and pay rent
    T [Call mom] 2026-12-25 rem=[0] #family
    T [Pay rent] 2026-12-25 rem=[0] #finance
good morning message to team
    T [Good morning message to team] 2026-12-25 #work
morning walk at 6 tomorrow
    T [Morning walk] 2026-12-26 06:00 #health
okay so what else let me think call the electrician that's it
    T [Call the electrician] 2026-12-25
call call the bank I need I need to buy milk
    T [Call the bank] 2026-12-25 #finance
    T [Buy milk] 2026-12-25
doctor's appointment on the 2nd at 11 am and haircut on 3rd evening
    E [Doctor's appointment] 2027-01-02 11:00 #health
    E [Haircut in the evening] 2027-01-03  // You said evening. Add a time if you want one.
take medicine every 8 hours
    T [Take medicine every 8 hours] 2026-12-25 #health
water the plants every 2 days
    T [Water the plants] 2026-12-25 rep=DAILY2[]
call mom today at 7
    T [Call mom] 2026-12-25 19:00 #family
call mom at 7 on Friday
    T [Call mom] 2026-12-25 ?07:00/19:00 'at 7' d?2026-12-25/2027-01-01 #family
add milk, eggs and bread to my shopping list
    T [Milk] 2026-12-25 list=shop
    T [Eggs] 2026-12-25 list=shop
    T [Bread] 2026-12-25 list=shop
add milk and eggs to my shopping list
    T [Milk] 2026-12-25 list=shop
    T [Eggs] 2026-12-25 list=shop
daily call mom at 9 pm
    T [Call mom] 2026-12-25 21:00 rep=DAILY1[] #family
call the bank buy milk pay the rent on 1st
    T [Call the bank] 2026-12-25 #finance
    T [Buy milk] 2026-12-25
    T [Pay the rent] 2027-01-01 #finance
send the documents I need to submit
    T [Send the documents I need to submit] 2026-12-25
help mom buy vegetables
    T [Help mom buy vegetables] 2026-12-25 #family
go to the market and buy vegetables
    T [Go to the market] 2026-12-25
    T [Buy vegetables] 2026-12-25
Call mom. Tomorrow evening. Buy milk.
    T [Call mom in the evening] 2026-12-26 #family  // You said evening. Add a time if you want one.
    T [Buy milk] 2026-12-25
On Friday. Call the bank. Buy milk.
    T [Call the bank] 2026-12-25 d?2026-12-25/2027-01-01 #finance
    T [Buy milk] 2026-12-25 d?2026-12-25/2027-01-01
Urgent. Call the bank.
    T [Call the bank] 2026-12-25 HIGH #finance
haan toh kal mujhe bank jaana hai aur milk buy karna hai
    T [Bank jaana] 2026-12-26 #finance
    T [Milk buy karna] 2026-12-26 d?2026-12-25/2026-12-26  // No day said, so the same day as the task before.
pay 5000 to Rahul
    T [Pay 5000 to Rahul] 2026-12-25 #finance
transfer 2,500 rupees to mom by Monday
    T [Transfer 2,500 rupees to mom] 2026-12-28 #family
meeting with Meera on 30/12 at 4:30 pm for 45 minutes in the Pune office
    E [Meeting with Meera in the Pune office] 2026-12-30 16:30-17:15 #work
I should probably renew the car insurance before 15th January
    T [Renew the car insurance] 2027-01-14 tentative #finance  // Before Fri 15 Jan, so the day before.
check the forecast numbers for Acme and send them to Meera by Monday 6 pm
    T [Check the forecast numbers for Acme and send them to Meera] 2026-12-28 18:00 #work
book train tickets for Hampi
    T [Book train tickets for Hampi] 2026-12-25 #travel
book cab for tomorrow 6 am
    T [Book cab for Sat 26 Dec 6 am] 2026-12-25 d?2026-12-25/2026-12-26  // The day in the words is what it's for. Pick the day to do it.
flight to Goa on 2nd Jan at 6:45 am, remind me 3 hours before
    E [Flight to Goa] 2027-01-02 06:45 rem=[180] #travel
go to gym tomorrow at 7 in the morning and then office call at 2 pm and then in the evening buy fruits
    T [Go to gym] 2026-12-26 07:00 #health
    T [Office call] 2026-12-26 14:00 d?2026-12-25/2026-12-26 #work  // No day said, so the same day as the task before.
    T [Buy fruits in the evening] 2026-12-26 d?2026-12-25/2026-12-26  // You said evening. Add a time if you want one. No day said, so the same day as the task before.
at 9 call Rahul
    T [Call Rahul] 2026-12-25 ?21:00/09:00 'at 9'
tomorrow at 9 call Rahul and at 11 meeting with team
    T [Call Rahul] 2026-12-26 ?09:00/21:00 'at 9'
    E [Meeting with team] 2026-12-26 ?11:00/23:00 'at 11' d?2026-12-25/2026-12-26 #work  // No day said, so the same day as the task before.
order pizza tonight at 9
    T [Order pizza] 2026-12-25 21:00
order pizza tonight
    T [Order pizza tonight] 2026-12-25  // You said tonight. Add a time if you want one.
file ITR by 31st July
    T [File ITR] 2027-07-31 #finance
send the invoice on the last working day of every month
    T [Send the invoice] 2026-12-31 rep=MONTHLY1[] {last working day} #finance
submit the timesheet every last working day of the month at 6 pm
    T [Submit the timesheet] 2026-12-31 18:00 rep=MONTHLY1[] {last working day} #work
clean the car every 2nd Saturday
    T [Clean the car] 2027-01-09 rep=MONTHLY1[6] {2nd Saturday}
pay the maid every month on the first working day
    T [Pay the maid] 2027-01-01 rep=MONTHLY1[] {first working day} #finance
stand up at 3 pm every working day
    T [Stand up] 2026-12-25 15:00 rep=DAILY1[] SKIP
team call every Friday at 9 pm except holidays
    T [Team call] 2026-12-25 21:00 rep=WEEKLY1[] SKIP #work
drink water every day
    T [Drink water] 2026-12-25 rep=DAILY1[]
read a book every night
    T [Read a book at night] 2026-12-25 rep=DAILY1[]  // You said night. Add a time if you want one.
every Sunday call grandma at 11 am
    T [Call grandma] 2026-12-27 11:00 rep=WEEKLY1[] #family
on Mondays and Thursdays no non veg
    T [No non veg] 2026-12-28 rep=WEEKLY1[1, 4]
buy gift for Priya's birthday on 14th January
    T [Buy gift for Priya's birthday] 2027-01-14
Priya's birthday on 14 January every year
    E [Priya's birthday] 2027-01-14 rep=YEARLY1[]
collect parcel from the post office between 3 and 5 pm
    T [Collect parcel from the post office] 2026-12-25 15:00-17:00
delete the old photos from my phone
    T [Delete the old photos from my phone] 2026-12-25
okay so basically I was thinking I need to clean the store room this weekend and also like fix the light
    T [Clean the store room] 2026-12-26 d?2026-12-26/2026-12-27
    T [Fix the light] 2026-12-25 d?2026-12-25/2026-12-26
talk to Ramesh about the brick wall and ask him about the bathroom tiles
    T [Talk to Ramesh about the brick wall and ask him about the bathroom tiles] 2026-12-25
Ask Rahul to send the deck
    T [Ask Rahul to send the deck] 2026-12-25 #work
buy a new charger, and, um, call the electrician
    T [Buy a new charger] 2026-12-25
    T [Call the electrician] 2026-12-25
cancel that subscription for Netflix
    T [Cancel that subscription for Netflix] 2026-12-25
cancel that

hello
    T [Hello] 2026-12-25
one two three
    T [One two three] 2026-12-25
make a list of groceries
    T [Make a list of groceries] 2026-12-25
make a reservation at 8 pm on Saturday for 4 people
    T [Make a reservation for 4 people] 2026-12-26 20:00
set up the heater app tomorrow at 11 am
    T [Set up the heater app] 2026-12-26 11:00
low priority clean the cupboard
    T [Clean the cupboard] 2026-12-25 LOW
clean the cupboard no rush
    T [Clean the cupboard] 2026-12-25 LOW
interview prep daily at 10 pm for 1 hour
    E [Interview prep] 2026-12-25 22:00-23:00 rep=DAILY1[]
Dinner with Rahul on Saturday at 8, no wait, Sunday
    E [Dinner with Rahul] 2026-12-27 20:00
no meeting tomorrow
    E [No meeting] 2026-12-26 #work
remind me tomorrow to call the bank
    T [Call the bank] 2026-12-26 rem=[0] #finance
remind me on 28th about the ideas submission
    T [Ideas submission] 2026-12-28 rem=[0]
book a table for Saturday at 8 pm for 4 people
    T [Book a table for Sat 26 Dec at 8 pm for 4 people] 2026-12-25 d?2026-12-25/2026-12-26  // The day in the words is what it's for. Pick the day to do it.
call the bank tomorrow and buy milk
    T [Call the bank] 2026-12-26 #finance
    T [Buy milk] 2026-12-25 d?2026-12-25/2026-12-26
Goa trip this weekend
    E [Goa trip] 2026-12-26..2026-12-27 #travel
On Monday. Call the bank. Buy milk.
    T [Call the bank] 2026-12-28 d?2026-12-25/2026-12-28 #finance  // No day said, so the same day as the task before.
    T [Buy milk] 2026-12-28 d?2026-12-25/2026-12-28  // No day said, so the same day as the task before.
On Monday call the bank, buy milk, and on Tuesday pay the rent and recharge the phone
    T [Call the bank] 2026-12-28 #finance
    T [Buy milk] 2026-12-28 d?2026-12-25/2026-12-28  // No day said, so the same day as the task before.
    T [Pay the rent] 2026-12-29 #finance
    T [Recharge the phone] 2026-12-29 d?2026-12-25/2026-12-29 #finance  // No day said, so the same day as the task before.
prepare for tomorrow's meeting
    T [Prepare for tomorrow's meeting] 2026-12-25 #work
prepare for the meeting tomorrow
    T [Prepare for the meeting] 2026-12-26 #work
meeting for Monday at 3 pm
    E [Meeting] 2026-12-28 15:00 #work
add a task for Monday to call the bank
    T [Call the bank] 2026-12-28 #finance
mom's birthday tomorrow
    E [Mom's birthday] 2026-12-26 #family
buy cake for mom's birthday tomorrow
    T [Buy cake for mom's birthday] 2026-12-26 #family
I have to call Ramesh today at 6 and ask about the tiles
    T [Call Ramesh and ask about the tiles] 2026-12-25 18:00
email the timesheet to Anita before 6 pm today
    T [Email the timesheet to Anita] 2026-12-25 18:00 #work
I need to go to the bank at 11 tomorrow and then I should pay the car EMI and please remind me to call the plumber on Tuesday at 10:30 a.m.
    T [Go to the bank] 2026-12-26 ?11:00/23:00 'at 11' #finance
    T [Pay the car EMI] 2026-12-26 d?2026-12-25/2026-12-26 #finance  // No day said, so the same day as the task before.
    T [Call the plumber] 2026-12-29 10:30 rem=[0]
dinner tonight with Rahul at 8:30
    E [Dinner with Rahul] 2026-12-25 20:30
tomorrow morning 9 o'clock standup
    E [Standup] 2026-12-26 09:00 #work
schedule a call with Rahul tomorrow at 5 pm
    E [Call with Rahul] 2026-12-26 17:00
schedule a call with Rahul
    T [Schedule a call with Rahul] 2026-12-25
set an alarm for 6 am
    T [Alarm] 2026-12-26 06:00  // That time has passed today, so tomorrow.
at 10 pm interview prep and at 11 pm sleep
    E [Interview prep] 2026-12-25 22:00
    T [Sleep] 2026-12-25 23:00
watch the planning video, 30 minutes
    T [Watch the planning video, 30 minutes] 2026-12-25
study Python for 2 hours tomorrow
    T [Study Python] 2026-12-26
next week I need to finish the deck and send it to Meera
    T [Finish the deck and send it to Meera] 2026-12-28 #work  // You said next week, so Monday. Change it if you know the day.
ideas case for Acme first draft by 5th January and then share it with my manager for review
    T [Ideas case for Acme first draft and then share it with my manager for review] 2027-01-05 #work
ask Ramesh whether the bathroom tiles are ready and if not then when they will be done
    T [Ask Ramesh whether the bathroom tiles are ready and if not then when they will be done] 2026-12-25
think about whether we should go to Goa by car or by train
    T [Think about whether we should go to Goa by car or by train] 2026-12-25 #travel
the thing with the AC guy needs to be sorted out before the store room is painted
    T [Thing with the AC guy needs to be sorted out before the store room is painted] 2026-12-25
I want to start waking up at 6 am every day from Monday
    T [Start waking up] 2026-12-28 06:00 rep=DAILY1[]
gym from Monday
    E [Gym] 2026-12-28 #health
leave on 28th and 29th December
    T [Leave] 2026-12-28..2026-12-29
apply for leave on 28th and 29th December
    T [Apply for leave on 28th and 29th December] 2026-12-25 d?2026-12-25/2026-12-28  // The day in the words is what it's for. Pick the day to do it.
take the car for service on Saturday morning at 10
    T [Take the car for service] 2026-12-26 10:00
pick up dad from the station at 6:15 pm today
    T [Pick up dad from the station] 2026-12-25 18:15 #family
check if phone backup works and tell Anita
    T [Check if phone backup works and tell Anita] 2026-12-25
Goa trip from 28th December to 1st January
    E [Goa trip] 2026-12-28..2027-01-01 #travel
order birthday gift for mom, it's on 5th March
    T [Order birthday gift for mom] 2027-03-05 #family
one buy milk two call the plumber three pay the bill
    T [Buy milk] 2026-12-25
    T [Call the plumber] 2026-12-25
    T [Pay the bill] 2026-12-25 #finance
number one buy milk number two call the plumber
    T [Buy milk] 2026-12-25
    T [Call the plumber] 2026-12-25
buy 2 kg onions, 1 kg tomatoes and coriander
    T [Buy 2 kg onions, 1 kg tomatoes and coriander] 2026-12-25
buy onions and tomatoes on the way home at 8
    T [Buy onions and tomatoes on the way home] 2026-12-25 ?20:00/08:00 'at 8'
remind me at 9 pm to take the medicine
    T [Take the medicine] 2026-12-25 21:00 rem=[0] #health
remind me every day at 9 pm to take the medicine
    T [Take the medicine] 2026-12-25 21:00 rep=DAILY1[] rem=[0] #health
remind me to take the medicine every day at 9 pm
    T [Take the medicine] 2026-12-25 21:00 rep=DAILY1[] rem=[0] #health
electricity bill 28 December
    T [Electricity bill] 2026-12-28 #finance
1 buy milk 2 call the plumber 3 pay the bill
    T [Buy milk] 2026-12-25
    T [Call the plumber] 2026-12-25
    T [Pay the bill] 2026-12-25 #finance
leave on 28th and 31st December
    T [Leave on 28th and 31st December] 2026-12-28
apply for leave on 28th and 31st December
    T [Apply for leave on 28th and 31st December] 2026-12-25 d?2026-12-25/2026-12-28  // The day in the words is what it's for. Pick the day to do it.
buy two shirts and one pant
    T [Buy two shirts and one pant] 2026-12-25
clean the house from Monday to Wednesday
    T [Clean the house from Monday to Wednesday] 2026-12-25 d?2026-12-25/2026-12-28  // The day in the words is what it's for. Pick the day to do it.
book a cab for tomorrow
    T [Book a cab for Sat 26 Dec] 2026-12-25 d?2026-12-25/2026-12-26  // The day in the words is what it's for. Pick the day to do it.
call Rahul on 28th and Meera on 29th
    T [Call Rahul] 2026-12-28
    T [Call Meera] 2026-12-29
call Rahul at 5 pm and Meera Patil at 6 pm
    T [Call Rahul] 2026-12-25 17:00
    T [Call Meera Patil] 2026-12-25 18:00
call Rahul at 5 pm and mom at 6 pm
    T [Call Rahul] 2026-12-25 17:00
    T [Call mom] 2026-12-25 18:00 #family
remind me tomorrow to submit the report by Friday
    T [Submit the report by Friday] 2026-12-26 rem=[0]
meet Rahul on Saturday or Sunday
    T [Meet Rahul on Saturday or Sunday] 2026-12-25 d?2026-12-25/2026-12-26  // The day in the words is what it's for. Pick the day to do it.
submit the report by Friday
    T [Submit the report] 2026-12-25 d?2026-12-25/2027-01-01
meeting tomorrow at 3 pm about the plan for Monday
    E [Meeting about the plan for Monday] 2026-12-26 15:00 #work
"""
}
