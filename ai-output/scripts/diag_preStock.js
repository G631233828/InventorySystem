try {
  db = db.getSiblingDB('inventory');
  print('=== 总记录数 ===');
  print('total=' + db.preStock.find({}).itcount());
  print('=== 按 status 分布 ===');
  db.preStock.aggregate([{$group:{_id:'$status', n:{$sum:1}}}]).forEach(function(x){print('status='+x._id+'  count='+x.n);});
  print('=== 卡死: status==1 且 实际>=预计(容差1e-9) ===');
  var stuck = db.preStock.find({
    status: 1,
    $expr: { $gte: [ { $subtract: [ '$actualReceiptQuantity', '$estimatedInventoryQuantity' ] }, -1e-9 ] }
  }).toArray();
  print('stuck_count=' + stuck.length);
  stuck.slice(0,20).forEach(function(d){
    print('  id='+d._id+' name='+(d.name||'')+' est='+d.estimatedInventoryQuantity+' act='+d.actualReceiptQuantity);
  });
  print('=== 其中含小数(est或act非整数)的卡死数 ===');
  print('decimal_stuck=' + stuck.filter(function(d){return (d.estimatedInventoryQuantity%1!==0)||(d.actualReceiptQuantity%1!==0);}).length);
  print('DONE-OK');
} catch(e) {
  print('QUERY-ERROR: ' + e);
}
